# Cristal Teclado

Teclado de Android en español con un panel translúcido, temas claro y oscuro, sugerencias locales y emojis 3D y un catálogo actualizado a Unicode Emoji 17.0. Compatible con Android 7.0 (API 24) en adelante.

## Probar la APK

1. Instala la APK y abre **Cristal Teclado**.
2. Pulsa **Activar teclado** y habilítalo en los ajustes de Android.
3. Vuelve a la app, elige **Cristal Teclado** y toca el campo de prueba.
4. Ajusta el tema en **Apariencia**. Mantén pulsada una vocal para ver sus tildes y toca la cara sonriente para abrir los emojis.

El desenfoque de las ventanas está disponible desde Android 12 en dispositivos compatibles, siempre que el sistema lo habilite. La translucidez deja ver el contenido que la app sitúa detrás del teclado. Ambos temas muestran los accesos a emojis sobre las teclas. Android gestiona los botones para ocultar el teclado y cambiar de método de entrada. Mientras escribes, aparecen sugerencias en español cuando hay coincidencias. El teclado inserta texto Unicode y la aplicación receptora dibuja los emojis con su propia fuente. El teclado no guarda el texto tecleado. La conexión de actualizaciones solo consulta la fuente HTTPS configurada.

## Recursos de emojis

- Arte 3D de Microsoft Fluent UI Emoji con licencia MIT. [Fluent UI Emoji](https://github.com/microsoft/fluentui-emoji/tree/1ffb34c752ecf5d402f04cfb4b392c77f57c54bc)
- Arte de Twemoji para las secuencias restantes. Copyright Twitter, Inc. y colaboradores de Twemoji, bajo CC BY 4.0. Se reencuadraron y convirtieron los PNG a hojas WebP. [Twemoji 17.0.3](https://github.com/jdecked/twemoji/tree/v17.0.3) · [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/)
- Nombres y secuencias de Unicode Emoji 17.0. [Datos de Unicode](https://www.unicode.org/Public/17.0.0/emoji/emoji-test.txt)

Las licencias están en los recursos de la APK. `tools/build-emoji-assets.py` genera las hojas y el catálogo a partir de los dos ZIP y el archivo `emoji-test.txt`. Para regenerarlos, usa Python con Pillow.

## Actualizaciones y ajustes

**Altura de teclas** permite cambiar la altura visible de 32 a 54 dp. El valor original es 40 dp. Un enlace privado `cristal.html?altura=42` abre la confirmación del ajuste a 42 dp. La página `tools/cristal.html` también presenta la APK y el último ajuste del índice privado. Para instalar una APK ya descargada, selecciónala desde **Actualizaciones**. Android conserva la confirmación de instalación.

Una fuente HTTPS legible directamente por la app permite descargar una versión desde **Buscar actualización** y recibir los ajustes de altura. La app consulta los ajustes al abrirse o al volver a mostrar el teclado, con un intervalo mínimo de cinco minutos. Solo aplica revisiones nuevas y conserva el valor anterior si falla la conexión. La APK debe tener el mismo paquete y firma que la instalada, y un código de versión mayor.

El índice `cristal-feed.json` puede incluir un bloque `release`, un bloque `profile` o ambos:

```json
{
  "release": {
    "versionCode": 7,
    "versionName": "0.1.6",
    "apkUrl": "https://ejemplo.com/cristal-teclado-0.1.6.apk",
    "sha256": "huella SHA-256 de la APK en hexadecimal"
  },
  "profile": {
    "revision": 1,
    "keyHeightDp": 40
  }
}
```

Para cambiar la altura desde el canal, aumenta `profile.revision` y ajusta `keyHeightDp`. Para publicar una compilación, sube primero la APK firmada y actualiza después el índice con su versión, URL y huella. `CRISTAL_PRIVATE_CHANNEL` permite incluir la URL de la página privada en la compilación. `CRISTAL_DEFAULT_FEED` permite incluir una fuente HTTPS predeterminada que no requiera inicio de sesión.

## Compilar

Usa un JDK 17 o posterior, Python 3, Android SDK Platform 35 y Android Build Tools 35.0.0. Configura `ANDROID_HOME` con la ruta del SDK. Si las herramientas están en otra carpeta, indícala con `ANDROID_BUILD_TOOLS`.

```sh
./build-apk.sh
```

La APK de prueba firmada queda en `dist/cristal-teclado-0.1.6.apk`. El script conserva la clave de prueba en `build/cristal-debug.jks` para poder instalar futuras versiones sobre la misma aplicación.
