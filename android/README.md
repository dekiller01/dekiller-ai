# Dekiller AI para Android

Aplicación Android nativa con Kotlin y Jetpack Compose.

## Compilar localmente

Requisitos: JDK 17, Android SDK 35 y Gradle 8.9.

Desde este directorio:

```bash
gradle assembleDebug
```

El APK de depuración se genera en `app/build/outputs/apk/debug/app-debug.apk`.

## Memoria local (etapa 2)

- Usa SQLite en el directorio privado de la aplicación Android.
- Permite crear, consultar, editar y eliminar recuerdos.
- Organiza recuerdos mediante categorías editables como personal, preferencias y proyectos.
- Incluye recuperación inicial por coincidencia de palabras clave.
- No guarda automáticamente el historial del chat ni envía recuerdos a un servidor.
- No almacenes contraseñas, claves API ni otros secretos como recuerdos.

La sincronización remota, autenticación y recuperación semántica se implementarán después de definir la API del Core.
