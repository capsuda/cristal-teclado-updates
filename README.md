# Cristal Teclado

Teclado de Android en español e inglés con un panel translúcido, temas claro y oscuro, sugerencias locales y emojis Noto 3D de Google con un catálogo Unicode Emoji 17.0. Compatible con Android 7.0 (API 24) en adelante.

## Probar la APK

1. Instala la APK y abre **Cristal Teclado**.
2. Pulsa **Activar teclado** y habilítalo en los ajustes de Android.
3. Vuelve a la app, elige **Cristal Teclado** y toca el campo de prueba.
4. Ajusta el tema en **Apariencia**. Mantén pulsada una vocal para ver sus tildes y toca la cara sonriente para abrir los emojis.

El desenfoque de las ventanas está disponible desde Android 12 en dispositivos compatibles, siempre que el sistema lo habilite. La translucidez deja ver el contenido que la app sitúa detrás del teclado. Los emojis sugeridos aparecen sobre las teclas de números y símbolos. Después de escribir un símbolo y pulsar espacio en un campo de texto, el teclado vuelve a las letras. La franja debajo de las teclas reserva espacio para los botones de Android. En los ajustes de Cristal Teclado, **Coma y punto junto al espacio** añade esos dos signos al teclado de letras. Mientras escribes, aparecen sugerencias en español cuando hay coincidencias. El teclado inserta texto Unicode y la aplicación receptora dibuja los emojis con su propia fuente. La pestaña del reloj muestra los últimos emojis elegidos en este dispositivo. El teclado guarda solo esa lista local de accesos recientes. Cristal Teclado consulta su canal oficial de GitHub para actualizaciones y ajustes.

## Novedades de 0.1.17

- La barra superior ofrece ajustes, edición, cambio de idioma y ocultar el teclado cuando no hay sugerencias.
- El teclado numérico aprovecha los espacios disponibles para mover el cursor y ocultar el teclado.
- En **Preferencias → Color de acento**, elige azul, violeta, jade, frambuesa o grafito.
- Las actualizaciones de la beta tienen su propio índice y conservan la comprobación de firma de Android.

## Novedades de 0.1.16

- Pulsa borrar justo después de una autocorrección para recuperar la palabra original. Pulsa espacio de nuevo para conservarla.
- Mantén pulsado **123** o **ABC** para editar la selección, pegar sin formato, deshacer o rehacer. Las acciones disponibles dependen del editor.
- En **Diccionario → Respuestas rápidas** puedes personalizar tres frases por idioma. Toca el icono de respuesta al comenzar un mensaje.
- Escribe palabras como «hola», «café» o «love» para elegir un emoji en la barra. Puedes borrar el historial en **Emojis, stickers y GIFs**.
- Las sugerencias de concordancia aplican reglas locales limitadas a expresiones frecuentes. Solo sustituyen la última palabra cuando eliges la propuesta.
- Usa **Cambiar campo de prueba** para alternar entre texto, correo, teléfono, número decimal y varias líneas.
- Los campos que solicitan desactivar el aprendizaje personalizado no muestran contactos, portapapeles, frases personalizadas ni palabras del diccionario personal.

## Recursos de emojis

- Glifos de Noto 3D Emoji v3.054 de Google con licencia SIL OFL 1.1. [Noto Emoji](https://github.com/googlefonts/noto-emoji/releases/tag/v2026-09-24-unicode18_0)
- Nombres y secuencias de Unicode Emoji 17.0. [Datos de Unicode](https://www.unicode.org/Public/17.0.0/emoji/emoji-test.txt)

Las licencias se incluyen en la APK. `tools/build-emoji-assets.py` extrae los glifos PNG de `Noto-3D-watch.ttf` y prepara las hojas WebP con el catálogo Unicode. Usa Pillow, fontTools y uharfbuzz para regenerarlas.

## Actualizaciones y ajustes

Si vienes de una versión anterior a la 0.1.9, instala manualmente la APK más reciente. Para las siguientes versiones, abre **Actualizaciones** y toca **Buscar actualización**. La app consulta GitHub y, si hay una versión más reciente, descarga y verifica la APK y abre el instalador de Android. Android muestra la confirmación de instalación. La APK de actualización debe tener el mismo paquete y firma que la instalada, y un código de versión mayor.

**Altura de teclas** permite cambiar la altura visible de 32 a 54 dp. El valor original es 40 dp. También puedes abrir un enlace de ajuste como `cristal.html?altura=42` para confirmar ese valor en la app.

## Canal de GitHub

El repositorio público `capsuda/cristal-teclado-updates` sirve las APK y el índice `latest.json` en GitHub Releases. La app trae integrado el canal oficial.

```text
https://github.com/capsuda/cristal-teclado-updates/releases/latest/download/latest.json
```

Una vez compilada la APK con la misma clave, publícala con `tools/publish-github-release.sh dist/cristal-teclado-0.1.17.apk`. El comando usa GitHub CLI autenticado, genera el índice a partir de la APK y ejecuta el flujo **Publish Android release**. GitHub Actions sube la APK y el índice a Releases y publica la versión tras verificar la huella. Cuando finalice correctamente, se puede borrar la rama temporal `release-staging/v0.1.17`.

El índice apunta a `ui-config.json` en la rama predeterminada del repositorio. Ese archivo empieza vacío para conservar los ajustes locales. Para enviar un cambio sin recompilar, edita el archivo y aumenta el número de revisión. Puedes omitir cualquiera de los ajustes. La app aplica revisiones nuevas al abrirse, al volver a mostrar el teclado o al pulsar **Buscar actualización**. Las consultas automáticas están separadas por un mínimo de cinco minutos.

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

La APK de prueba firmada queda en `dist/cristal-teclado-0.1.17.apk`. El script conserva la clave de prueba en `build/cristal-debug.jks` para poder instalar futuras versiones sobre la misma aplicación.

Para trabajar desde otro equipo, clona `https://github.com/capsuda/cristal-teclado-updates.git`. Para firmar una actualización con la clave existente, define `CRISTAL_KEYSTORE` con la ruta a tu copia privada del almacén y configura `CRISTAL_KEYSTORE_PASSWORD` en tu entorno. `CRISTAL_KEY_ALIAS` permite seleccionar el alias. Conserva el almacén de firma fuera del repositorio.

## Pruebas y canal beta

Ejecuta `tools/test.sh` para comprobar el motor local. Después de compilar con `./build-apk.sh`, ejecuta `tools/test-android.sh` con Maven, curl, unzip y sha512sum disponibles. Usa Robolectric en API 24 y 35 y descarga dependencias de Maven Central y Google Maven. Las pruebas no requieren un teléfono. Antes de publicar una actualización estable conviene comprobar en un dispositivo real el dictado, los gestos, los permisos y la instalación sobre la versión anterior.

`tools/build-beta.sh` genera `dist/cristal-teclado-0.1.17-beta.apk` con el paquete independiente `com.cristalteclado.beta` y la clave local de pruebas `build/cristal-beta.jks`. La beta se instala junto a la versión estable y tiene ajustes separados. Para pasar de la beta 0.1.16 a la 0.1.17, descarga la APK de GitHub e instálala encima. Desde la beta 0.1.17, usa **Actualizaciones → Buscar actualización** para consultar el canal beta. Conserva la clave de pruebas si quieres instalar otra beta encima.

Con `IME_ALL_SDKS=1 tools/test-android.sh` puedes ejecutar los casos de Android en las doce API de 24 a 35. Para reproducir la prueba larga, ejecuta `IME_SEED=172528 IME_STEPS=5000 IME_EDITORS=200 tools/test-android.sh`.

`tools/publish-beta.sh dist/cristal-teclado-0.1.17-beta.apk` verifica la firma, el paquete, la alineación y el código de versión. Añadir `--publish` publica el binario y el índice en ramas separadas de GitHub mediante una operación atómica. El índice apunta al archivo por su identificador de commit y contiene su SHA-256.

El script de publicación estable comprueba el certificado de la versión 0.1.15 antes de subir archivos al repositorio oficial. Una clave nueva, aunque use el mismo alias, no sirve para actualizar esa instalación.

## Licencia

El código y los scripts propios se publican bajo la licencia [MIT](LICENSE). Los recursos de emojis y los datos Unicode conservan sus licencias incluidas en la APK.
