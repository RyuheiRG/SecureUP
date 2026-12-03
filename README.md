# SecureUP

Aplicación Android de seguridad digital personal: verifica contraseñas filtradas sin exponerlas, escanea códigos QR y analiza la URL antes de permitir abrirla, y guarda el historial de escaneos en el dispositivo.

Proyecto académico de **Desarrollo de Aplicaciones Móviles** (Kotlin + Jetpack Compose + MVVM).

> **Rama de trabajo:** `develop`. `main` es solo el cascarón inicial del repositorio.
> **Entrega actual:** [`26.3.1`](https://github.com/RyuheiRG/SecureUP/releases/tag/v26.3.1) — 2 de diciembre de 2026.

---

## Estado de la entrega

| Módulo | Estado | Detalle |
| --- | --- | --- |
| Autenticación | ✅ | Registro y login reales contra la API REST (`/api/auth/*`), con `auth_hash` derivado en el dispositivo |
| Verificador de brechas | ✅ | HIBP Pwned Passwords con k-anonimato (solo se envía el prefijo SHA-1 de 5 caracteres) |
| Escáner QR | ✅ | CameraX + ML Kit, cámara o imagen de la galería, análisis local de la URL |
| Resultado del escaneo | ✅ | Veredicto local + verificación remota con Google Safe Browsing a través del backend |
| Historial | ✅ | Persistencia en Room, exportación a PDF y borrado |
| Inicio | ✅ | Security Score calculado con el historial real |
| Perfil | ✅ | Cuenta de la sesión y cierre de sesión |
| Identidad visual | ✅ | Splash nativo con logo de marca e ícono de launcher definitivo |
| Bóveda de contraseñas | ➖ | Fuera del alcance de esta entrega por decisión de equipo |
| Empaquetado y firma | ✅ | APK y AAB de release firmados con keystore propia; ver [guía de firma](docs/FIRMA_Y_EMPAQUETADO.md) |

### Release v26.3.1

Los artefactos firmados están publicados en
[GitHub Releases v26.3.1](https://github.com/RyuheiRG/SecureUP/releases/tag/v26.3.1):

| Artefacto | Tamaño | SHA-256 |
| --- | ---: | --- |
| `SecureUP-26.3.1-release.apk` | 34 857 332 B | `57946D53728B3BA8CB3C34A08ABAA38735DDC910B0F51407D8625AE0ABA795EE` |
| `SecureUP-26.3.1-release.aab` | 22 457 691 B | `4282190F04454A209791C04CCA0A2CD0CC399C4A48DB47027B1619BC6A365325` |

El APK está firmado con la clave de release (`CN=SecureUP`). Si tienes instalada
una build de depuración, desinstálala antes: las firmas son distintas.

## Capturas

| Splash | Onboarding |
| --- | --- |
| ![Splash](docs/evidencias/reporte/app-01-splash.jpg) | ![Onboarding](docs/evidencias/reporte/app-02-onboarding-1.jpg) |

| Inicio (Security Score) | Escáner QR |
| --- | --- |
| ![Inicio](docs/evidencias/reporte/app-06-inicio.jpg) | ![Escáner](docs/evidencias/reporte/app-08-escaner.jpg) |

Capturas de la app en un teléfono físico, tomadas el 29/11/2026 durante el desarrollo. Las
capturas del APK release 26.3.1 (resultados QR, historial y perfil con la versión visible) no
estaban disponibles al cierre; se declaran pendientes y no se sustituyen por las de 26.2.1.

## Funcionalidades

### Verificador de brechas

- La contraseña se escribe solo para la consulta y se borra del estado al terminar.
- Se normaliza a NFC, se calcula `SHA-1` y se envían **únicamente los 5 primeros caracteres** del hash a `api.pwnedpasswords.com`.
- El resto del hash se compara localmente; la contraseña completa nunca sale del dispositivo.
- Se usa la cabecera `Add-Padding` para que el tamaño de la respuesta no revele información.
- Errores de red, servidor y respuestas inválidas se muestran con mensajes claros.

### Escáner QR

- Vista de cámara con CameraX; cada `ImageProxy` se libera siempre.
- Detección con ML Kit Barcode Scanning, en el dispositivo.
- También se puede elegir una imagen de la galería (Photo Picker, sin permisos de almacenamiento).
- `UrlAnalyzer` aplica reglas locales: esquema permitido, HTTPS, IP como host, punycode, user-info, acortadores y longitud excesiva.
- Solo las URLs **seguras** ofrecen el botón «Abrir en el navegador». Las sospechosas o peligrosas nunca se abren automáticamente.
- **Sin duplicados:** si la cámara entrega el mismo QR en varios fotogramas, se registra una sola vez en el historial.

### Historial y PDF

- Entidad `ScanHistoryEntity` en Room (versión 2, esquema exportado en `app/schemas/`).
- **Historial por cuenta:** cada fila guarda el UUID del usuario de la sesión y todas las consultas filtran por él. Dos personas que inicien sesión en el mismo teléfono no ven los escaneos de la otra. La migración v1→v2 descarta los registros anteriores porque no tenían dueño conocido.
- Exportación a PDF con `PdfDocument` y el selector de documentos del sistema (SAF), sin permisos de almacenamiento. El documento usa la tipografía Inter de la app, cabecera de marca, tarjetas de resumen por veredicto, tabla con filas alternas y píldoras de color, y pie «Página X de Y». La geometría y la paginación están en `PdfLayout`, con pruebas unitarias; `ScanHistoryPdfWriterDeviceTest` comprueba en dispositivo que el PDF abre y que cada página tiene contenido. Ejemplo del resultado: [`docs/pdf-historial-ejemplo.png`](docs/pdf-historial-ejemplo.png).
- Borrado completo con diálogo de confirmación; solo borra los registros de la cuenta activa.

### Inicio y perfil

- `HomeViewModel` observa Room y calcula el score de la cuenta activa: `100 − 30 × peligrosas − 10 × sospechosas`, acotado a 0–100.
- Perfil muestra el correo de la sesión, la versión y permite cerrar sesión.

## Stack

- **Kotlin** 2.2.10 · **Jetpack Compose** (BOM 2024.09.00) · **Material 3**
- **MVVM**: `ui → viewmodel → repository → Room / Retrofit`
- **Room** 2.8.5 con **KSP**
- **Retrofit** 2.12.0 + `converter-scalars`
- **CameraX** 1.6.2 · **ML Kit Barcode Scanning** 17.3.0
- `minSdk 26` · `targetSdk 35` · `compileSdk 37`
- `versionName 26.3.1` · `versionCode 3` · release firmado con keystore propia (RSA 4096)
- APK debug probado en un dispositivo físico (Android 16, API 36) y en emulador (API 35)

## Backend

La API REST es un proyecto aparte:
[`RyuheiRG/backend-secureup`](https://github.com/RyuheiRG/backend-secureup),
desplegado en AWS (EC2 + nginx + TLS) y consumido por la app en
**https://secureup-api.ddns.net/**.

```powershell
curl https://secureup-api.ddns.net/health
# {"status":"ok","uptime_seconds":...}
```

Endpoints activos en esta entrega: `GET /health`, `GET /api/auth/salt?email=`,
`POST /api/auth/register`, `POST /api/auth/login` y `POST /api/qr-check` (con JWT
`Bearer`). La verificación de URLs con Google Safe Browsing pasa por el backend,
que guarda la API key; la app nunca la conoce. `/api/vault`, el re-cifrado, el
cambio de contraseña maestra y `DELETE /api/account` quedan fuera de alcance.

> La instancia corre en **AWS Academy** y puede apagarse al cerrar el laboratorio.
> Si la app no conecta, revisa primero el health check; el arranque puede tardar
> uno o dos minutos.

## Arquitectura

```
Compose (ui/screens)  ──eventos──▶  ViewModel (StateFlow)  ──▶  Repository
        ▲                                                        │
        └────────────── UiState ◀───────────────────────────────┘
                                                     │
                                    ┌────────────────┴────────────────┐
                                    ▼                                 ▼
                          Room (historial QR)              Retrofit (HIBP)
```

- Las pantallas solo pintan estado y emiten eventos; no contienen red, base de datos ni criptografía.
- Cada pantalla tiene su ViewModel con un `UiState` inmutable expuesto como `StateFlow`.
- Los repositorios deciden el origen de los datos. Las operaciones de E/S corren en `Dispatchers.IO`.
- `AppGraph` (service locator) se inicializa en `SecureUpApplication` y compone las dependencias en `AppContainer`.

### Estructura de paquetes

```
com.secureup.app/
├── di/                 # AppGraph, AppContainer
├── domain/
│   ├── model/          # User, ScanRecord, ScanVerdict
│   ├── repository/     # AuthRepository, BreachRepository, ScanHistoryRepository
│   └── security/       # UrlAnalyzer
├── data/
│   ├── local/          # Room: entidad, DAO, base de datos
│   ├── remote/         # HibpApi, NetworkModule
│   ├── repository/     # implementaciones + SessionManager
│   ├── scanner/        # QrCodeReader (ML Kit para galería)
│   ├── export/         # ScanHistoryPdfWriter
│   └── crypto/         # CryptoManager (entrega anterior)
├── viewmodel/          # Auth, Breach, Scanner, ScanResult, Home, History, Profile
└── ui/
    ├── screens/        # una pantalla por archivo
    ├── components/     # botones, campos, badges, barras, tarjetas
    ├── navigation/     # NavHost y rutas
    └── theme/          # tokens de DESIGN.md
```

## Seguridad

- La contraseña maestra nunca se guarda ni se envía; solo vive en memoria durante la sesión.
- El módulo `CryptoManager` (`PBKDF2WithHmacSHA256` + HKDF-Expand de un bloque y `AES-256-GCM` con nonce aleatorio de 12 bytes, AAD = UUID de la entrada) está implementado y cubierto por pruebas, pero **la bóveda no forma parte de esta entrega**, así que no hay pantallas que lo usen todavía.
- HIBP se consulta directamente desde la app porque **no requiere API key**; el k-anonimato limita la petición al prefijo del hash.
- `android:allowBackup="false"`, un solo componente exportado (el launcher), permisos mínimos (`INTERNET`, `CAMERA` en tiempo de ejecución) y `usesCleartextTraffic="false"`.
- Sin logs de contraseñas, hashes, tokens ni contenido de peticiones.
- `FLAG_SECURE` en las pantallas donde se escribe una contraseña (login, registro y verificador de brechas): no se pueden capturar ni grabar (`ui/components/SecureScreen.kt`).
- El historial de escaneos está separado por cuenta: el `userId` sale de la sesión y el repositorio es el único que lo conoce, así la UI nunca puede pedir los datos de otro usuario.
- URLs de QR tratadas como no confiables: se muestra siempre la URL completa y nunca se abre automáticamente.

## Compilar y probar

Requisitos: JDK 17 o superior, Android SDK con API 37 y un dispositivo/emulador con API 26+.

```powershell
# Compilar APK debug
.\gradlew assembleDebug
# APK: app/build/outputs/apk/debug/app-debug.apk

# Pruebas unitarias (123 pruebas)
.\gradlew testDebugUnitTest

# Análisis estático
.\gradlew lintDebug
```

Resultado de la última verificación: **123 pruebas, 0 fallos** y **lint 0 errores, 28 advertencias**.

Para generar los artefactos de entrega (APK y AAB firmados) se necesita la keystore
configurada en `local.properties`; el procedimiento completo está en
[docs/FIRMA_Y_EMPAQUETADO.md](docs/FIRMA_Y_EMPAQUETADO.md):

```powershell
.\gradlew assembleRelease bundleRelease
```

El build de release usa por defecto `https://secureup-api.ddns.net/`. La propiedad
`-Psecureup.apiBaseUrl` existe para apuntar a otro entorno HTTPS al publicar.

## Alcance y limitaciones

- **La bóveda de contraseñas, el cambio de contraseña maestra y la eliminación de cuenta no forman parte de esta entrega** por decisión de equipo; la pestaña «Bóveda» se sustituye por «Brechas».
- El backend es un proyecto aparte (API REST). Release apunta a `https://secureup-api.ddns.net/`; debug usa `http://10.0.2.2:8080/` por defecto o la URL de `local.properties` para un teléfono físico.
- La verificación de URLs combina el análisis heurístico local (`UrlAnalyzer`) con Google Safe Browsing a través del backend; si el backend no responde, el escaneo queda «sin verificar» y nunca se muestra como seguro.
- El historial se guarda sin cifrar en la base local porque solo contiene URLs y veredictos, no credenciales.

## Documentación

- [Manual técnico (DOCX)](docs/MANUAL_TECNICO.docx) · [PDF](docs/MANUAL_TECNICO.pdf)
- [Reporte técnico (HTML)](docs/REPORTE_TECNICO.html) · [PDF](docs/REPORTE_TECNICO.pdf)
- [Firma y empaquetado (procedimiento y evidencias)](docs/FIRMA_Y_EMPAQUETADO.md)
- [Contrato y guía del backend](https://github.com/RyuheiRG/backend-secureup/blob/main/BACKEND.md)
- [Diseño y tokens](DESIGN.md)
- [Reglas del proyecto](AGENTS.md)

## Repositorio

- `main`: cascarón inicial (estructura, documentación y configuración).
- `develop`: rama de integración; todo cambio llega por Pull Request desde `feature/*`.
- Releases: la versión estable se etiqueta como `vAA.M.m` desde `develop`.
- Entrega actual: [v26.3.1](https://github.com/RyuheiRG/SecureUP/releases/tag/v26.3.1).
