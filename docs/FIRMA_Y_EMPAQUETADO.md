# Firma y empaquetado — SecureUP 26.3.2

Procedimiento reproducible para generar el **APK** y el **AAB** de release firmados,
verificar la firma e instalarlos en un dispositivo. No contiene contraseñas ni claves
privadas: solo nombres de propiedades y comandos.

> **Estado:** keystore creada, firma configurada y ambos artefactos generados y
> verificados el 3 de diciembre de 2026 con la URL HTTPS del backend nuevo
> (`https://secureup.ddns.net/`). Instalados sobre la release anterior en el
> teléfono de pruebas; falta publicar el release.

---

## 1. Identificación de la versión

| Dato | Valor | Dónde se define |
| --- | --- | --- |
| Nombre de la app | `Secure UP` | `res/values/strings.xml` (`app_name`) |
| Identificador | `com.secureup.app` | `app/build.gradle.kts` (`applicationId`) |
| `versionName` | `26.3.2` | `app/build.gradle.kts` |
| `versionCode` | `4` | `app/build.gradle.kts` |
| `minSdk` / `targetSdk` | 26 / 35 | `app/build.gradle.kts` |
| `compileSdk` | 37 | `app/build.gradle.kts` |

`versionCode` debe aumentar en cada entrega; si no, Android no instala la nueva
versión sobre la anterior.

## 2. KeyStore

Se genera **una sola vez**, fuera del repositorio (`*.jks` está en `.gitignore`).

```powershell
keytool -genkeypair -v -storetype PKCS12 `
  -keystore C:\Users\darkr\keystores\secureup-release.jks `
  -alias secureup -keyalg RSA -keysize 4096 -validity 10000 `
  -dname "CN=SecureUP, OU=Mobile, O=SecureUP, L=NA, ST=NA, C=MX"
```

`keytool` pregunta la contraseña del almacén y la de la clave; no se escribe en el
comando para que no quede en el historial de la consola.

| Dato | Valor |
| --- | --- |
| Archivo | `C:\Users\darkr\keystores\secureup-release.jks` |
| Tipo | PKCS12 |
| Alias | `secureup` |
| Algoritmo | RSA 4096 bits |
| Validez | 10 000 días |
| DN del certificado | `CN=SecureUP, OU=Mobile, O=SecureUP, L=NA, ST=NA, C=MX` |
| Huella SHA-256 | `47:03:5A:17:9B:DE:0D:A5:28:24:FB:72:9F:7B:98:82:7F:E0:71:7E:EB:DE:DA:A1:79:E0:08:11:2C:5E:CD:44` |

Comprobación del contenido:

```powershell
keytool -list -keystore C:\Users\darkr\keystores\secureup-release.jks
```

**Respaldo obligatorio:** si la keystore o su contraseña se pierden, no se podrá
publicar una actualización con el mismo `applicationId`.

## 3. Configuración de la firma

Las credenciales van en `local.properties` (ignorado por Git). Solo se listan los
nombres de las propiedades:

```properties
secureup.storeFile=C:/ruta/a/secureup-release.jks
secureup.storePassword=…
secureup.keyAlias=secureup
secureup.keyPassword=…
```

`app/build.gradle.kts` lee esas cuatro propiedades y crea `signingConfigs.release`
solo si las cuatro existen; ese bloque se asigna a `buildTypes.release`. Sin
credenciales, `assembleRelease` produce un APK **sin firmar** (útil para CI o para
verificar que el proyecto compila) y `assembleDebug` no se ve afectado.

## 4. Compilación

El default de release ya es el backend desplegado y usa HTTPS
(`https://secureup.ddns.net/`), así que basta con:

```powershell
.\gradlew assembleRelease bundleRelease
```

`-Psecureup.apiBaseUrl` sigue disponible para apuntar a otro entorno al publicar:

```powershell
.\gradlew assembleRelease bundleRelease "-Psecureup.apiBaseUrl=https://otro.entorno/"
```

| Artefacto | Ruta |
| --- | --- |
| APK firmado | `app/build/outputs/apk/release/app-release.apk` |
| AAB firmado | `app/build/outputs/bundle/release/app-release.aab` |

En la compilación del 3 de diciembre de 2026 con el dominio nuevo se obtuvieron:

| Artefacto | Tamaño | SHA-256 |
| --- | --- | --- |
| APK | 33.24 MB (34 857 332 bytes) | `FDB3E27A3B413F219C6BC1AC84A8E993721386DD3B375B8CDCCFF23AA5A91F2E` |
| AAB | 21.42 MB (22 457 652 bytes) | `FC786A27B3E696E0A3C8B2C0107F115830D11AA4DAE43D31DD17B16595AB9607` |

La URL de AWS queda dentro del `BuildConfig` de ambos artefactos (comprobado en los
`classes.dex`), así que el APK y el AAB apuntan al backend desplegado y ya no
contienen `secureup-api.ddns.net`.

Estos artefactos se construyeron **sin pasar `-P`**, usando el default de
`app/build.gradle.kts`, y reemplazan a los del 2 de diciembre, que apuntaban al
dominio retirado.

## 5. Verificación de la firma

APK (`apksigner` dentro de `build-tools`):

```powershell
& "$env:LOCALAPPDATA\Android\Sdk\build-tools\36.0.0\apksigner.bat" `
  verify --print-certs app\build\outputs\apk\release\app-release.apk
```

Salida real:

```
Signer #1 certificate DN: CN=SecureUP, OU=Mobile, O=SecureUP, L=NA, ST=NA, C=MX
Signer #1 certificate SHA-256 digest: 47035a179bde0da52824fb729f7b98827fe0717eebdedaa179e008112c5ecd44
```

AAB (`jarsigner` y `keytool`):

```powershell
jarsigner -verify app\build\outputs\bundle\release\app-release.aab
keytool -printcert -jarfile app\build\outputs\bundle\release\app-release.aab
```

Salida real: `jar verified.` y el mismo certificado `CN=SecureUP` con huella
`47:03:5A:17:…:2C:5E:CD:44`, es decir, APK y AAB están firmados con la misma clave.

Datos del paquete instalable:

```powershell
& "$env:LOCALAPPDATA\Android\Sdk\build-tools\36.0.0\aapt2.exe" dump badging `
  app\build\outputs\apk\release\app-release.apk
```

```
package: name='com.secureup.app' versionCode='4' versionName='26.3.2'
targetSdkVersion:'35'
application-label:'Secure UP'
launchable-activity: name='com.secureup.app.MainActivity'
```

## 6. Instalación y comprobación en el dispositivo

1. Desinstalar antes la build de debug (firmas distintas):
   `adb uninstall com.secureup.app`.
2. Instalar: `adb install app\build\outputs\apk\release\app-release.apk`
   (o copiar el APK al teléfono y permitir la instalación desde esa fuente).
3. Abrir la app y comprobar: splash → onboarding → registro → login →
   Inicio → Escáner → Brechas → Historial → Perfil.
4. Comprobar que el perfil muestra `SecureUP 26.3.2`.
5. Intentar una captura de pantalla en login, registro y verificador de brechas:
   debe fallar (o salir en negro) por `FLAG_SECURE`.

> **Comprobado el 3 de diciembre de 2026:** el APK se instaló con
> `adb install -r` sobre la release anterior (misma clave de firma, se conservan los
> datos), la app arranca sin errores y el backend nuevo responde: `/health` 200,
> registro 201, login 200, `https://example.com/` → `SAFE` y la URL de malware →
> `DANGEROUS` con amenaza `MALWARE`. Queda pendiente el recorrido manual de la UI.

## 7. Lista de verificación

| Comprobación | Estado |
| --- | --- |
| KeyStore generada y respaldada fuera del repo | ✅ |
| `signingConfigs.release` configurado sin secretos en Git | ✅ |
| APK de release generado y firmado | ✅ |
| AAB de release generado y firmado | ✅ |
| Firma del APK verificada con `apksigner` | ✅ |
| Firma del AAB verificada con `jarsigner` y `keytool` | ✅ |
| `versionCode` / `versionName` de la entrega | ✅ (`4` / `26.3.2`) |
| Compilado con la URL HTTPS definitiva | ✅ (`https://secureup.ddns.net/`) |
| Instalado y probado en un teléfono limpio | ⏳ |
| Publicado como release `v26.3.2` con APK y AAB | ⏳ |

Las sumas SHA-256 de los artefactos se recalculan con:

```powershell
Get-FileHash app\build\outputs\apk\release\app-release.apk -Algorithm SHA256
Get-FileHash app\build\outputs\bundle\release\app-release.aab -Algorithm SHA256
```
