# AGENTS.md — SecureUP

> Lee este archivo completo antes de tocar código. Si algo aquí contradice una petición, avísame antes de actuar.
> Responde siempre en español. Los identificadores de código van en inglés.

## 1. Qué es el proyecto

App Android de seguridad digital personal (proyecto universitario, materia Desarrollo de Aplicaciones Móviles, binas).
Tres módulos bajo una sola cuenta:

1. **Vault**: guarda contraseñas cifradas en el dispositivo y verifica si fueron expuestas en brechas (k-anonimato).
2. **Escáner QR**: lee un QR con la cámara, muestra la URL y la verifica contra un servicio de reputación antes de permitir abrirla.
3. **Perfil**: ver cuenta, cerrar sesión, cambiar contraseña maestra, eliminar cuenta.

Pantallas (20 frames en Figma): Splash, Onboarding (2), Registro, Login, Desbloqueo, Dashboard (Security Score), Bóveda (lista, detalle, nueva credencial), Verificador de brechas (+ resultados), Escáner QR (+ resultados, historial), Perfil (+ cerrar sesión, cambiar contraseña maestra). Navegación inferior: Inicio, Bóveda, Escáner, Perfil. El detalle de cada pantalla está en `DESIGN.md`.

## 2. Stack y versiones

- Android Studio Meerkat 2024.3.1. Lenguaje: **Kotlin**. UI: **Jetpack Compose + Material 3** (sin XML ni ViewBinding).
- Paquete base: `com.secureup.app`. Proyecto Gradle con Kotlin DSL (`build.gradle.kts`).
- Verifica `minSdk`, `targetSdk` y versiones reales en `app/build.gradle.kts` y en el version catalog (`gradle/libs.versions.toml`) antes de asumir nada.
- Este repo es **solo la app Android**. El backend es un proyecto aparte ([RyuheiRG/backend-secureup](https://github.com/RyuheiRG/backend-secureup)), desplegado en AWS (EC2 + nginx + TLS) en https://secureup-api.ddns.net/; su código no vive aquí.
- Entorno: Windows + PowerShell. Compilar con `.\gradlew assembleDebug`.

## 3. Cómo debes trabajar conmigo (importante)

Soy principiante en Kotlin y Android. Es mi primera app. No puedo detectar por mi cuenta si el código que generas es incorrecto o inseguro, así que:

- **Pasos pequeños**: una funcionalidad o archivo a la vez. No generes la app completa de golpe.
- **Explica cada cambio** en 2-5 líneas: qué hace, por qué así, y qué concepto de Kotlin/Compose usa.
- **Muestra qué archivos creas o modificas** antes de hacerlo. No toques archivos fuera del alcance de la tarea.
- **Pide confirmación antes de agregar una dependencia** nueva. Indica nombre, versión y para qué sirve. No inventes versiones: consúltalas en la documentación oficial o en Maven.
- **No inventes APIs.** Si no estás seguro de que una clase o función existe en la versión usada, consulta la documentación (sección 9). Si no puedes abrir el enlace, dilo.
- Después de cada cambio, ejecuta `.\gradlew assembleDebug` y reporta el resultado real. No digas "debería compilar" sin haberlo comprobado.
- No ejecutes `git commit`, `git push` ni comandos destructivos (borrar carpetas, `git reset --hard`) sin que yo lo pida.
- Si hay varias formas válidas de resolver algo, compáralas en pocas líneas (ventajas/desventajas) y recomienda una.
- Si hay incertidumbre o un supuesto, decláralo explícitamente.

### 3.1 Git y ramas

Remoto: `origin` → https://github.com/RyuheiRG/SecureUP.git

- **`main` es el cascarón**: solo contiene la estructura inicial del proyecto (carpetas, documentación y configuración), nunca código funcional. No recibe merges de `develop` ni commits de desarrollo. Las versiones estables se publican desde `develop`.
- **`develop`** es la rama de integración. Todo llega ahí **solo mediante Pull Request** desde una rama `feature/*`; nunca con commits ni `push` directo.
- Cada cambio nace de la `develop` más reciente en su propia rama `feature/<tema>` (kebab-case, corto, **en inglés**: `feature/vault-room`, `feature/login-accessibility`). La política del curso solo admite el prefijo `feature/`: no se usan `feat/`, `fix/`, `docs/` ni `chore/`.
- **Antes de empezar**: `git switch develop` y `git pull --ff-only`. Nunca se empieza una rama desde una `develop` desactualizada.
- **Al terminar**: `git push -u origin feature/<tema>` y **Pull Request hacia `develop`** en GitHub, con título, descripción, justificación y evidencia de funcionamiento. El merge lo hace el responsable tras revisar; **no se hace `merge` local a `develop`**.
- Si el `git push` se rechaza por *non-fast-forward* (alguien más subió antes), hacer `git pull` y resolver; **nunca** `git push --force`.
- Prohibido `git push --force` / `--force-with-lease` en `main` o `develop`, y prohibido `git reset --hard` sin que yo lo pida.
- Los finales de línea los controla `.gitattributes` (`eol=lf` en el repo, `eol=crlf` en `*.bat`). No se cambia `core.autocrlf` ni se commitea un archivo entero solo por saltos de línea.
- **Commits en inglés**, pequeños y con prefijo conventional commits (`feat:`, `fix:`, `docs:`, `chore:`). Un commit = un cambio con sentido propio; nada de "varios cambios" mezclados. Ejemplo: `feat(a11y): announce bottom bar tabs as selectable`.
- Antes de commitear: `.\gradlew assembleDebug` y `.\gradlew lintDebug` deben pasar (0 errores). Si algo falla, no se commitea.
- **Nunca se sube**: `local.properties`, `build/`, `.gradle/`, `.idea/`, `*.iml`, `*.jks`/keystores, ni secretos, claves o tokens. Ya están en `.gitignore`; si algo así aparece en `git status`, no se agrega.
- No se sube código que no compile, con logs sensibles o con datos de prueba que parezcan reales.

### 3.2 Versiones y releases

- Formato `AA.M.m`: año de dos dígitos, cambio mayor y cambio menor (por ejemplo `26.1.1`). Los contadores empiezan en 1.
- La versión se refleja en `versionName` de `app/build.gradle.kts` al publicar una entrega estable, no en cada commit.
- Cada versión estable se registra como **release de GitHub** con tag `vAA.M.m`, creado **desde `develop`**. Nunca desde `main`.

## 4. Arquitectura: MVVM (requisito de la maestra)

Patrón: **View (Compose) → ViewModel → Repository → fuentes de datos (Room local / Retrofit remoto)**.

- Las pantallas Compose **solo pintan estado y emiten eventos**. Sin lógica de negocio, sin red, sin criptografía.
- Cada pantalla tiene su `ViewModel`, que expone estado con `StateFlow` (un `data class` de UiState por pantalla).
- Los `Repository` deciden de dónde vienen los datos. Los ViewModel nunca llaman a Retrofit ni a Room directamente.
- Operaciones de red/BD/cripto en corrutinas (`viewModelScope`, `Dispatchers.IO`), nunca en el hilo principal.
- Una clase, una responsabilidad. Nombres claros, funciones cortas, sin código duplicado ni "God classes".

### Estructura de paquetes objetivo

```
com.secureup.app/
├── ui/
│   ├── screens/        # LoginScreen.kt, DashboardScreen.kt, ...
│   ├── components/     # SecureUpButton, SecureUpTextField, CredentialCard, StatusBadge, ...
│   ├── navigation/     # NavHost y rutas
│   └── theme/
├── viewmodel/          # AuthViewModel, VaultViewModel, ScannerViewModel
├── data/
│   ├── remote/         # Retrofit: ApiService, DTOs
│   ├── local/          # Room: entidades, DAOs, base de datos
│   ├── crypto/         # CryptoManager (PBKDF2 + AES-GCM)
│   └── repository/     # AuthRepository, VaultRepository, ScanRepository
└── model/              # modelos de dominio (Usuario, VaultEntry, ScanResult)
```

## 4.1 Diseño (fuente de verdad: `DESIGN.md`)

- La interfaz sigue el diseño de Figma, resumido en `DESIGN.md` (tokens, componentes, inventario de pantallas). **No inventes estilos, colores ni textos.** Si `DESIGN.md` no cubre algo o lo marca "POR CONFIRMAR", pregúntame.
- Los tokens viven en `ui/theme` (`Color.kt`, `Type.kt`, `Dimens.kt`, `Theme.kt`). Prohibido usar hex o tamaños sueltos en pantallas.
- Las pantallas componen componentes de `ui/components/`; no definen estilos propios.
- Textos de interfaz en español dentro de `strings.xml`. Código en inglés.
- Los frames de Figma repiten prefijos (hay tres pares con el mismo código, p. ej. "A06"): refiérete a ellos por **nombre completo**.
- La sección "Pendientes de decisión" de `DESIGN.md` lista puntos sin resolver. No los implementes hasta que yo los resuelva.
- Si el servidor MCP de Figma está conectado, úsalo **solo para leer valores exactos de un frame concreto** (radios, estados). No regeneres pantallas a partir de él.
- El MCP de Figma es de solo lectura. Nunca uses herramientas que escriban o modifiquen el archivo de Figma.
- Íconos: se importan como Vector Asset (XML en res/drawable/, prefijo ic_) desde el SVG exportado de Figma. No agregues material-icons-extended ni otras librerías de íconos.

## 5. Alcance (no te pases de aquí)

Dentro del alcance de esta entrega (26.3.1): registro/login, verificación de brecha, escaneo de QR + verificación de URL, historial de escaneos aislado por cuenta y perfil (logout). La bóveda de contraseñas, el re-cifrado y el cambio de contraseña maestra quedan **fuera del alcance**. Eliminar cuenta está **pendiente**: no existe en el diseño.

**Fuera del alcance** (no lo implementes ni lo propongas como trabajo actual): sincronización en tiempo real entre dispositivos, desbloqueo biométrico, moderación, notificaciones push, iOS, cualquier "mejora" no pedida. El respaldo/restauración del vault es **manual**.

## 6. Reglas de seguridad (no negociables)

1. **Nunca implementes criptografía propia.** Solo primitivas estándar de la plataforma (`javax.crypto`, Android Keystore). Prohibido: AES en modo ECB, claves fijas en el código, IV/nonce reutilizado, `Random` en vez de `SecureRandom`.
2. **La contraseña maestra nunca se guarda ni se envía al servidor**, ni siquiera cifrada. Solo vive en memoria durante la sesión.
3. **La clave de cifrado del vault nunca sale del dispositivo ni se persiste.** Se deriva de la contraseña maestra + `salt` y vive solo en RAM.
4. **Una sola derivación costosa y dos etiquetas.** `masterKey = PBKDF2(contraseña_maestra, salt, iteraciones)`; de ella salen `auth_hash` y la clave del vault con `HMAC-SHA256(masterKey, etiqueta || 0x01)` (HKDF-Expand de un bloque). Con dos derivaciones PBKDF2 y salts que elige el servidor, un servidor malicioso puede devolver `salt_vault` como `salt_auth` y recibir la clave del vault disfrazada de `auth_hash`; con una sola derivación, `authHash` es una salida de HMAC con otra etiqueta y no se puede convertir en la clave del vault.
5. **Nunca loggear** contraseñas, hashes, tokens, claves, ni el contenido de requests de auth/vault (`Log.d` incluido). Revisa que no queden logs sensibles.
6. **Sin secretos en el código ni en el repo.** Ninguna API key en la app. Excepción aprobada (2026-11-09): HIBP Pwned Passwords se consulta **directo desde la app** porque no requiere clave y el k-anonimato ya limita la petición al prefijo de 5 caracteres del SHA-1. Safe Browsing se consulta a través del backend (`POST /api/qr-check`), que guarda la API key; la app nunca la conoce. Si hace falta configuración local, va en `local.properties` (ya está en `.gitignore`).
7. **Solo HTTPS.** Excepción permitida: tráfico en claro a `10.0.2.2` (emulador → backend local) únicamente en build `debug`, mediante `network_security_config`.
8. Tokens de sesión: **no usar `EncryptedSharedPreferences` ni `androidx.security:security-crypto`** (deprecada). Usar Jetpack DataStore + cifrado AES-GCM con clave en Android Keystore (o Tink, si lo aprobamos).
9. Desactivar capturas de pantalla (`FLAG_SECURE`) en pantallas que muestren contraseñas.
10. Validar y sanear toda entrada de usuario. En el QR, tratar la URL como no confiable: nunca abrirla sin mostrar el veredicto antes.
11. Si detectas una vulnerabilidad o mala práctica en código existente, **repórtala aunque no te lo haya pedido**.
12. AndroidManifest: `android:allowBackup="false"` (o exclusiones en `dataExtractionRules`/`fullBackupContent`), un solo componente exportado (el launcher) y permisos mínimos (`CAMERA` en tiempo de ejecución, `INTERNET`).
13. QR: abrir solo `http`/`https`, mostrar siempre la URL completa y nunca abrir automáticamente.

## 7. Diseño criptográfico y de API (referencia)

**Cliente**
- Clave del vault y `auth_hash`: **una sola derivación** `masterKey = PBKDF2WithHmacSHA256(contraseña_normalizada_NFC, salt, iteraciones, 256 bits)` y después **HKDF-Expand de un bloque** (RFC 5869): `auth_hash = HMAC-SHA256(masterKey, "secureup-auth-v1" || 0x01)` y `clave_vault = HMAC-SHA256(masterKey, "secureup-vault-v1" || 0x01)`. Con dos PBKDF2 y salts que elige el servidor, un servidor malicioso puede devolver `salt_vault` como `salt_auth` y recibir la clave del vault disfrazada de `auth_hash`. Usar el valor de iteraciones recomendado hoy por OWASP (verificar en el enlace de la sección 9; no usar menos de 600 000 sin avisarme). La contraseña se **normaliza a NFC** (`java.text.Normalizer`) antes de derivar: "ñ" puede llegar como `U+00F1` o como `n` + `U+0303`, y sin normalizar la misma contraseña escrita en dos teclados daría claves distintas.
- Cifrado de cada entrada: `AES-256-GCM`, nonce aleatorio de 12 bytes por operación, tag de 128 bits. El blob guardado es `[0x01][nonce 12][ciphertext + tag]`: un solo `ByteArray` con byte de versión, para poder migrar de algoritmo sabiendo qué formato tiene cada fila. GCM autentica: si el descifrado falla, tratarlo como manipulación.
- **AAD = UUID de la entrada**, generado en el cliente. Ata el blob a su entrada: si el servidor intercambia dos blobs, el descifrado falla en vez de mostrar la contraseña de otra cuenta.
- El cliente **rechaza** cualquier `iterations` fuera de `[600 000, 3 000 000]` aunque venga del servidor: un backend comprometido no puede degradar el KDF ni colgar el dispositivo con un valor absurdo. También rechaza cualquier `kdf_version` distinta de la que implementa.
- `kdf_version` y `kdf_iterations` se guardan **por usuario**. Si OWASP sube el coste, los vaults viejos se siguen derivando con su valor original y se migran al cambiar la contraseña maestra; por eso no basta con una constante en el código.
- Brecha (k-anonimato): `SHA-1(password)` → enviar solo los **5 primeros caracteres** del hash; comparar el resto localmente. La contraseña completa nunca sale del dispositivo.
- Cambiar contraseña maestra: descifrar todo con la clave vieja, re-cifrar todo con la nueva, subir el vault completo en **una sola operación atómica**.

**Endpoints activos (backend)**
`GET /health` · `GET /api/auth/salt?email=` (devuelve `salt`, `kdf_version` y `kdf_iterations`) · `POST /api/auth/register` · `POST /api/auth/login` · `POST /api/qr-check`
Autenticación con JWT de vida corta en header `Authorization: Bearer`.
`/api/vault`, el cambio de contraseña maestra y `DELETE /api/account` quedan fuera de esta entrega.

**Tablas (backend)**: `usuarios` (id UUID, email único, auth_hash, kdf_salt, kdf_version, kdf_iterations), `vault_entries` (id UUID **generado en el cliente** —es el AAD del cifrado—, user_id, blob, timestamps), `scan_history` (id, user_id, url, veredicto, scanned_at). FK con `ON DELETE CASCADE`. `vault_entries` y `scan_history` están reservadas: en esta entrega la app no las usa.

**Local (Room)**: historial de escaneos con `userId` (aislado por cuenta) y migraciones exportadas en `app/schemas/`. Nunca texto plano de credenciales en disco.

**Escáner QR**: CameraX + ML Kit Barcode Scanning (procesa en el dispositivo). Pedir permiso `CAMERA` en tiempo de ejecución y explicar por qué se necesita. Liberar cada `ImageProxy` al terminar de analizarlo.

## 8. Orden de implementación (no saltes pasos)

1. Reorganizar paquetes; agregar la fuente Inter (`res/font/`) y los tokens de `DESIGN.md` en `ui/theme`; crear los componentes base en `ui/components/`.
2. UI de Login/Registro + `AuthViewModel` con `UiState`, usando un repositorio **falso** (sin red).
3. Navegación (Compose Navigation): Login → Dashboard con barra inferior.
4. `CryptoManager` (PBKDF2 + AES-GCM) **con pruebas unitarias**: cifrar→descifrar, nonce distinto por operación, fallo al alterar un byte del ciphertext.
5. Vault local con Room + pantallas Vault (lista, detalle, nueva entrada). **Fuera del alcance de esta entrega.**
6. Retrofit + `AuthRepository` real contra el backend. Aquí entra `<uses-permission android:name="android.permission.INTERNET" />` (no antes: un permiso sin uso viola el mínimo privilegio). Al añadir `network_security_config`, recordar que el XML manda sobre `android:usesCleartextTraffic` desde API 24: la excepción de `10.0.2.2` va solo en `src/debug/res/xml/` y la versión de `src/main/res/xml/` prohíbe el tráfico en claro. Verificar en la documentación antes de implementarlo.
7. Verificación de brecha.
8. Escáner QR + resultado + historial. Aquí entran `<uses-permission android:name="android.permission.CAMERA" />` (en tiempo de ejecución) y `<uses-feature android:name="android.hardware.camera.any" android:required="false" />`.
9. Perfil (logout). El cambio de contraseña maestra y la eliminación de cuenta quedan **fuera del alcance de esta entrega**.

Marca aquí el paso en el que vamos: **Paso actual: 9 — cierre de la entrega 26.3.1.** La bóveda (paso 5), el re-cifrado y el cambio de contraseña maestra quedan **fuera del alcance**; el historial de escaneos en Room cubre la persistencia.

## 9. Documentación oficial (consultar antes de usar una API)

- Kotlin: https://kotlinlang.org/docs/home.html
- Fuente Inter (Google Fonts): https://fonts.google.com/specimen/Inter
- Figma MCP server (opcional): https://help.figma.com/hc/en-us/articles/32132100833559-Guide-to-the-Dev-Mode-MCP-Server
- Compose: https://developer.android.com/develop/ui/compose
- Material 3 en Compose: https://developer.android.com/develop/ui/compose/designsystems/material3
- Compose Navigation: https://developer.android.com/develop/ui/compose/navigation
- Guía de arquitectura / ViewModel: https://developer.android.com/topic/architecture
- Room: https://developer.android.com/training/data-storage/room
- DataStore: https://developer.android.com/topic/libraries/architecture/datastore
- Android Keystore: https://developer.android.com/privacy-and-security/keystore
- Retrofit: https://square.github.io/retrofit/
- CameraX: https://developer.android.com/media/camera/camerax
- ML Kit Barcode Scanning: https://developers.google.com/ml-kit/vision/barcode-scanning/android
- OWASP Password Storage: https://cheatsheetseries.owasp.org/cheatsheets/Password_Storage_Cheat_Sheet.html
- Have I Been Pwned (Pwned Passwords): https://haveibeenpwned.com/API/v3#PwnedPasswords
- Google Safe Browsing: https://developers.google.com/safe-browsing

Si la documentación contradice este archivo, dímelo y propón la corrección.