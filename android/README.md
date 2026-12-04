# Dekiller AI para Android

Aplicación Android nativa con Kotlin y Jetpack Compose. Esta primera etapa establece una base independiente del backend actual.

## Compilar localmente

Requisitos: JDK 17, Android SDK 35 y Gradle 8.9.

Desde este directorio:

```bash
gradle assembleDebug
```

El APK de depuración se genera en:

`app/build/outputs/apk/debug/app-debug.apk`

## Seguridad y arquitectura

- La aplicación no contiene claves de proveedores ni secretos del backend.
- La conexión al Core y la autenticación se incorporarán en una etapa posterior.
- La memoria local se añadirá con almacenamiento privado del dispositivo; la sincronización remota requerirá una API autenticada y almacenamiento persistente en el servidor.
- No se debe usar almacenamiento público para conversaciones privadas.
