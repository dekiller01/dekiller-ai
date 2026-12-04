# Dekiller AI para Android

Aplicación Android nativa con Kotlin y Jetpack Compose.

## Memoria local

- SQLite privado en el dispositivo.
- Crear, consultar, editar y eliminar recuerdos.
- Búsqueda inicial por coincidencia de palabras clave.

## Chat conectado al Core

- El cliente usa el endpoint compatible con Anthropic `POST /v1/messages`.
- Configura la URL base HTTPS y, si el servidor lo exige, el token de acceso.
- Los recuerdos relacionados se añaden al campo `system` de la solicitud; no se envía toda la base de recuerdos.
- El token introducido no se persiste y desaparece al cerrar el proceso.
- El historial de chat solo vive en memoria durante la sesión; la persistencia de conversaciones es una etapa posterior.
- No se incluyen claves de proveedores ni secretos dentro del APK.

## Compilar

Requisitos: JDK 17, Android SDK 35 y Gradle 8.9.

```bash
gradle assembleDebug
```
