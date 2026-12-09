# CodeX IDE

IDE móvil nativo para Android (Jetpack Compose + Sora Editor).

## Obtener el APK desde GitHub

1. Sube el proyecto a un repositorio de GitHub (rama `main`).
2. Ve a **Actions → Build APK**. Se ejecuta solo en cada push, o manualmente con **Run workflow**.
3. Al terminar, abre la ejecución y descarga el artefacto **codex-ide-debug-apk** (APK instalable directamente).

### APK release firmado (opcional)

Crea tu keystore una sola vez:

```bash
keytool -genkeypair -v -keystore my-upload-key.jks -alias upload \
  -keyalg RSA -keysize 2048 -validity 10000
base64 -w0 my-upload-key.jks   # macOS: base64 -i my-upload-key.jks
```

En **Settings → Secrets and variables → Actions** añade:

| Secret | Valor |
|---|---|
| `KEYSTORE_BASE64` | salida del comando base64 |
| `STORE_PASSWORD` | contraseña del keystore |
| `KEY_PASSWORD` | contraseña de la clave |
| `KEY_ALIAS` | (opcional) alias, por defecto `upload` |

Con los secrets presentes, el workflow también genera **codex-ide-release-apk**.

### Publicar una Release

```bash
git tag v1.0
git push --tags
```

El APK se adjunta automáticamente a la Release de GitHub.

## Compilar en local

```bash
./gradlew assembleDebug   # APK en app/build/outputs/apk/debug/
```

Requiere JDK 17+ y Android SDK (API 36).


## Discord Rich Presence (Android)

CodeX IDE puede mostrar en tu perfil de Discord que lo estás usando. Usa el **Discord Social SDK**
oficial (Rich Presence por RPC **sin autenticación**, disponible en Android desde Social SDK 1.10).
Requiere la app de Discord instalada y con sesión iniciada en el mismo teléfono.

> Estado: el código está integrado y probado con pruebas unitarias, pero **no se ha verificado con la
> app de Discord en un teléfono real**. Hasta comprobarlo, no se debe dar por funcionando.

### Qué se envía (privacidad)
Ajustes → **Discord Rich Presence**: activar/desactivar, mostrar proyecto, lenguaje y nombre de archivo.
Por defecto solo se muestra el lenguaje. Nunca se envían rutas completas ni el contenido del código.
Si desactivas el nombre del proyecto o del archivo, ese dato no sale del teléfono.

### Configuración (una vez)
1. En el [Developer Portal](https://discord.com/developers/applications) crea una aplicación llamada
   *CodeX IDE* (ese nombre es el que verán tus amigos) y activa **Discord Social SDK** (Getting Started).
2. Copia el **Application ID** (es público). **No uses ni guardes el Client Secret en este proyecto.**
3. En GitHub: *Settings → Secrets and variables → Actions → Variables* → crea la variable
   `DISCORD_APPLICATION_ID`. En local: `DISCORD_APPLICATION_ID=... ./gradlew assembleDebug`
   o añade la línea en `local.properties`.
4. En *Downloads* del mismo apartado baja el SDK para C++/Android y copia `discord_partner_sdk.aar`
   a `app/libs/`. Sin ese archivo la app compila igual, pero el ajuste mostrará
   «esta compilación no incluye el Discord Social SDK».

El `.aar` está en `.gitignore` a propósito: revisa los términos del SDK antes de subirlo a un repositorio
público. Si tu repositorio es privado y te lo permiten, borra la línea `app/libs/*.aar` de `.gitignore`.

Por defecto se compila solo `arm64-v8a`; para más ABIs: `-PdiscordAbis=arm64-v8a,x86_64`
(deben existir en el AAR).


## Inicio de sesión con Discord (nombre de usuario y perfil)

Ajustes → **Discord Integration** → **Iniciar sesión con Discord**. Tras autorizar en el navegador, la app
muestra tu **avatar, nombre y @usuario** en Ajustes y en el panel del explorador del editor.

- OAuth2 con PKCE como **cliente público** (sin Client Secret en la app). Permisos pedidos: `openid sdk.social_layer_presence`.
- El *refresh token* se guarda cifrado con el Android Keystore y fuera de las copias de seguridad; al abrir la app la sesión
  se restaura sola. **Cerrar sesión** borra el token guardado.
- Developer Portal → OAuth2: activa **Public Client** y registra el redirect `discord-<APPLICATION_ID>:/authorize/callback`
  (el manifest lo toma de `DISCORD_APPLICATION_ID` mediante el placeholder `discordRedirectScheme`).

> Estado: escrito contra las cabeceras del SDK incluido en `app/libs/discord_partner_sdk.aar`, pero **sin compilar ni probar en
> un teléfono**. Si falla el build, el log de GitHub Actions dirá qué línea de `discord_bridge.cpp` ajustar.
