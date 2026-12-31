# Cristal Teclado

Teclado de Android en español con un panel translúcido, temas claro y oscuro, sugerencias locales y emojis 3D y un catálogo actualizado a Unicode Emoji 17.0. Compatible con Android 7.0 (API 24) en adelante.

## Probar la APK

1. Instala la APK y abre **Cristal Teclado**.
2. Pulsa **Activar teclado** y habilítalo en los ajustes de Android.
3. Vuelve a la app, elige **Cristal Teclado** y toca el campo de prueba.
4. Ajusta el tema en **Apariencia**. Mantén pulsada una vocal para ver sus tildes y toca la cara sonriente para abrir los emojis.

El desenfoque de las ventanas está disponible desde Android 12 en dispositivos compatibles, siempre que el sistema lo habilite. La translucidez deja ver el contenido que la app sitúa detrás del teclado. Ambos temas muestran los accesos a emojis sobre las teclas. Android gestiona los botones para ocultar el teclado y cambiar de método de entrada. Mientras escribes, aparecen sugerencias en español cuando hay coincidencias. El teclado inserta texto Unicode y la aplicación receptora dibuja los emojis con su propia fuente. El teclado no solicita acceso a Internet ni guarda el texto tecleado.

## Recursos de emojis

- Arte 3D de Microsoft Fluent UI Emoji con licencia MIT. [Fluent UI Emoji](https://github.com/microsoft/fluentui-emoji/tree/1ffb34c752ecf5d402f04cfb4b392c77f57c54bc)
- Arte de Twemoji para las secuencias restantes. Copyright Twitter, Inc. y colaboradores de Twemoji, bajo CC BY 4.0. Se reencuadraron y convirtieron los PNG a hojas WebP. [Twemoji 17.0.3](https://github.com/jdecked/twemoji/tree/v17.0.3) · [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/)
- Nombres y secuencias de Unicode Emoji 17.0. [Datos de Unicode](https://www.unicode.org/Public/17.0.0/emoji/emoji-test.txt)

Las licencias están en los recursos de la APK. `tools/build-emoji-assets.py` genera las hojas y el catálogo a partir de los dos ZIP y el archivo `emoji-test.txt`. Para regenerarlos, usa Python con Pillow.

## Compilar

Usa un JDK 17 o posterior, Python 3, Android SDK Platform 35 y Android Build Tools 35.0.0. Configura `ANDROID_HOME` con la ruta del SDK. Si las herramientas están en otra carpeta, indícala con `ANDROID_BUILD_TOOLS`.

```sh
./build-apk.sh
```

La APK de prueba firmada queda en `dist/cristal-teclado-0.1.5.apk`. El script conserva la clave de prueba en `build/cristal-debug.jks` para poder instalar futuras versiones sobre la misma aplicación.
