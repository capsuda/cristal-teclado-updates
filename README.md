# Cristal Teclado

Teclado de Android en español con un panel translúcido, temas claro y oscuro, sugerencias locales y emojis de Google Noto Color Emoji. Compatible con Android 7.0 (API 24) en adelante.

## Probar la APK

1. Instala la APK y abre **Cristal Teclado**.
2. Pulsa **Activar teclado** y habilítalo en los ajustes de Android.
3. Vuelve a la app, elige **Cristal Teclado** y toca el campo de prueba.
4. Ajusta el tema en **Apariencia**. Mantén pulsada una vocal para ver sus tildes y toca la cara sonriente para abrir los emojis.

El desenfoque de las ventanas está disponible desde Android 12 en dispositivos compatibles, siempre que el sistema lo habilite. La translucidez deja ver el contenido que la app sitúa detrás del teclado. El panel incluye la fuente abierta Noto Color Emoji. El teclado inserta texto Unicode y la aplicación receptora dibuja los emojis con su propia fuente. El teclado no solicita acceso a Internet ni guarda el texto tecleado. [Google Noto Emoji](https://github.com/googlefonts/noto-emoji/tree/v2.047)

## Compilar

Usa un JDK 17 o posterior, Python 3, Android SDK Platform 35 y Android Build Tools 35.0.0. Configura `ANDROID_HOME` con la ruta del SDK. Si las herramientas están en otra carpeta, indícala con `ANDROID_BUILD_TOOLS`.

```sh
./build-apk.sh
```

La APK de prueba firmada queda en `dist/cristal-teclado-0.1.1.apk`. El script conserva la clave de prueba en `build/cristal-debug.jks` para poder instalar futuras versiones sobre la misma aplicación.
