# Cristal Teclado

Teclado de Android en español con un panel translúcido, temas claro y oscuro, sugerencias locales y emojis Noto 3D de Google con un catálogo Unicode Emoji 17.0. Compatible con Android 7.0 (API 24) en adelante.

## Probar la APK

1. Instala la APK y abre **Cristal Teclado**.
2. Pulsa **Activar teclado** y habilítalo en los ajustes de Android.
3. Vuelve a la app, elige **Cristal Teclado** y toca el campo de prueba.
4. Ajusta el tema en **Apariencia**. Mantén pulsada una vocal para ver sus tildes y toca la cara sonriente para abrir los emojis.

El desenfoque de las ventanas está disponible desde Android 12 en dispositivos compatibles, siempre que el sistema lo habilite. La translucidez deja ver el contenido que la app sitúa detrás del teclado. Ambos temas muestran los accesos a emojis sobre las teclas. La franja debajo de las teclas reserva espacio para los botones de Android. En los ajustes de Cristal Teclado, **Coma y punto junto al espacio** añade esos dos signos al teclado de letras. Mientras escribes, aparecen sugerencias en español cuando hay coincidencias. El teclado inserta texto Unicode y la aplicación receptora dibuja los emojis con su propia fuente. El teclado no guarda el texto tecleado. La conexión de actualizaciones solo consulta la fuente HTTPS configurada.

## Recursos de emojis

- Glifos de Noto 3D Emoji v3.054 de Google con licencia SIL OFL 1.1. [Noto Emoji](https://github.com/googlefonts/noto-emoji/releases/tag/v2026-09-24-unicode18_0)
- Nombres y secuencias de Unicode Emoji 17.0. [Datos de Unicode](https://www.unicode.org/Public/17.0.0/emoji/emoji-test.txt)

Las licencias se incluyen en la APK. `tools/build-emoji-assets.py` extrae los glifos PNG de `Noto-3D-watch.ttf` y prepara las hojas WebP con el catálogo Unicode. Usa Pillow, fontTools y uharfbuzz para regenerarlas.

## Actualizaciones y ajustes

**Altura de teclas** permite cambiar la altura visible de 32 a 54 dp. El valor original es 40 dp. Un enlace privado `cristal.html?altura=42` abre la confirmación del ajuste a 42 dp. La página `tools/cristal.html` también presenta la APK y el último ajuste del índice privado. Para instalar una APK ya descargada, selecciónala desde **Actualizaciones**. Android conserva la confirmación de instalación.

Una fuente HTTPS legible directamente por la app permite descargar una versión desde **Buscar actualización** y recibir los ajustes de altura. La app consulta los ajustes al abrirse o al volver a mostrar el teclado, con un intervalo mínimo de cinco minutos. Solo aplica revisiones nuevas y conserva el valor anterior si falla la conexión. La APK debe tener el mismo paquete y firma que la instalada, y un código de versión mayor.

El índice `cristal-feed.json` puede incluir un bloque `release`, un bloque `profile` o ambos:

```json
{
  "release": {
    "versionCode": 9,
    "versionName": "0.1.8",
    "apkUrl": "https://ejemplo.com/cristal-teclado-0.1.8.apk",
    "sha256": "huella SHA-256 de la APK en hexadecimal"
  },
  "profile": {
    "revision": 1,
    "keyHeightDp": 40
  }
}
```

Para cambiar la altura desde el canal, aumenta `profile.revision` y ajusta `keyHeightDp`. Para publicar una compilación, sube primero la APK firmada y actualiza después el índice con su versión, URL y huella. `CRISTAL_PRIVATE_CHANNEL` permite incluir la URL de la página privada en la compilación. `CRISTAL_DEFAULT_FEED` permite incluir una fuente HTTPS predeterminada que no requiera inicio de sesión.

## Canal de GitHub

El repositorio público `capsuda/cristal-teclado-updates` sirve las APK y el índice `latest.json` en GitHub Releases. Desde la versión 0.1.8, ese índice es la fuente predeterminada. La versión 0.1.7 admite el mismo enlace en **Actualizaciones → Configurar fuente HTTPS**.

```text
https://github.com/capsuda/cristal-teclado-updates/releases/latest/download/latest.json
```

Una vez compilada la APK con la misma clave, publícala con `tools/publish-github-release.sh dist/cristal-teclado-0.1.8.apk`. El comando usa GitHub CLI autenticado, genera el índice a partir de la APK y ejecuta el flujo **Publish Android release**. GitHub Actions sube la APK y el índice a Releases y publica la versión tras verificar la huella. Cuando finalice correctamente, se puede borrar la rama temporal `release-staging/v0.1.8`.

El índice apunta a `ui-config.json` en la rama predeterminada del repositorio. Ese archivo empieza vacío para conservar los ajustes locales. Para enviar un cambio sin recompilar, edita el archivo y aumenta el número de revisión. Puedes omitir cualquiera de los ajustes. La app aplica revisiones nuevas al volver a mostrar el teclado o al pulsar **Buscar actualización**.

```json
{
  "profile": {
    "revision": 1,
    "keyHeightDp": 42,
    "sidePunctuation": true
  }
}
```

## Compilar

Usa un JDK 17 o posterior, Python 3, Android SDK Platform 35 y Android Build Tools 35.0.0. Configura `ANDROID_HOME` con la ruta del SDK. Si las herramientas están en otra carpeta, indícala con `ANDROID_BUILD_TOOLS`.

```sh
./build-apk.sh
```

La APK de prueba firmada queda en `dist/cristal-teclado-0.1.8.apk`. El script conserva la clave de prueba en `build/cristal-debug.jks` para poder instalar futuras versiones sobre la misma aplicación.

Para trabajar desde otro equipo, clona `https://github.com/capsuda/cristal-teclado-updates.git`. Para firmar una actualización con la clave existente, define `CRISTAL_KEYSTORE` con la ruta a tu copia privada del almacén y configura `CRISTAL_KEYSTORE_PASSWORD` en tu entorno. `CRISTAL_KEY_ALIAS` permite seleccionar el alias. Conserva el almacén de firma fuera del repositorio.

## Licencia

El código y los scripts propios se publican bajo la licencia [MIT](LICENSE). Los recursos de emojis y los datos Unicode conservan sus licencias incluidas en la APK.
