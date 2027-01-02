package com.cristalteclado.android;

import java.text.Normalizer;
import java.util.Locale;

final class SpanishWords {
    static final Locale SPANISH = Locale.forLanguageTag("es");
    private static final String[] WORDS = (
            "hola gracias yo estoy está esto esta estas estábamos estás están estando estar estamos "
            + "estuvo espero esperar esperando es eres era eres éramos ello ella ellos ellas el él en entre "
            + "buen bueno buenos buenas bien bonito besos bonito bienvenida bienvenido "
            + "día días dime digo diciendo dijo dinero directo dirección "
            + "cómo como comer comida comiendo con contigo contento contra compra comprar compré "
            + "cuando cuánto cuál cuáles cuál cualquier cualquiera casa caso casi cada cambio camino "
            + "quiero quiere quieres queremos querer querido querida quizás que qué quedar quedamos quedó "
            + "por porque porqué puedo puedes puede podido podemos poder puedan para parece parecer pasar "
            + "pasado paso parte palabra palabras padre padres después desde decir decía deseamos "
            + "de del dentro donde dónde dormir dos duda adelante adiós ahí ahora algo alguien alguna "
            + "algunos algunas allá allí así aquí ayer antes hasta haber había hay hoy hora horas "
            + "hablar hablo hablamos hablando hacer hace hacemos hacéis hecho haces has han haces hacía "
            + "mañana más mas menos mensaje mensajes mejor mejores mismo misma mucho muchas muchas ningún "
            + "nada nadie necesito necesita necesitar nos nosotros nuestro nueva nuevo nuevas número "
            + "tú tu tus te tengo tenga tenemos tener tenía trabajo trabajar tarde tardes también tal "
            + "tanto tan todos todas todo todavía tiempo tiempos tipo título tres tranquilo "
            + "sí si sin siempre su sus soy somos son señor señora solo sólo sola sobre "
            + "saber sé sabes sabe sabía salir sale salido salud saludo saludos semana semanas "
            + "un una uno unos unas usted ustedes último única único útil uso usar "
            + "va voy vas vamos van vaya venir viene vienes véase ver verdad veo vemos vida "
            + "viaje volver vos vale listo lista lindo luego lugar lugares libre leer recuerdo respuesta "
            + "responder rápido razón pregunta preguntar primero primero próxima próximo problema "
            + "problemas persona personas pero pues poco poner pongo palabra perdón permiso "
            + "me mi mí mis muy mira mirar momento importante idea igual imagen imágenes "
            + "amigo amiga amigos amigas amor año años música foto fotos feliz favor familia "
            + "genial grande grandes gusto gusta gustan gustó gustar gracias grupo "
            + "juntos junto julio junio ciudad cinco cuatro seis siete ocho nueve diez mejor "
            + "escuela español fácil difícil increíble increíblemente opinión opción teléfono teclado "
            + "Android prueba probar escribir escribe escribo escrito corazón noches "
            + "cumpleaños reunión reuniones información confirmación dirección ubicación "
            + "llegando llegué llego llegas llegamos camino enseguida pronto minutos minuto segundos "
            + "disculpa disculpas disculpe claro perfecto excelente acuerdo entendido gracias igualmente "
            + "puerta calle oficina universidad compras supermercado banco tarjeta pago precio pedido "
            + "miércoles sábado lunes martes jueves viernes domingo mediodía noche fin próximo próxima "
            + "café desayuno almuerzo cena restaurante agua transporte autobús avión coche carro "
            + "conexión internet batería cargador computadora pantalla aplicación actualización "
            + "código contraseña archivo enlace correo llamada llamar llamo llámame video vídeo "
            + "cuándo quién quiénes cuánto cuántos cómo también además quizás jamás ojalá ánimo "
            + "bebé niño niña niños pequeña pequeño mamá papá hermano hermana abuela abuelo "
            + "abrazo abrazos cuídate cariño salud suerte éxito bendiciones noticias encanta "
            + "encantado encantada mucho alegro quería preguntar ayuda ayudar ayudas envía pásame "
            + "avísame dime mándame puedes podrías podría gustaría").split(" ");

    static String prefix(CharSequence before) {
        if (before == null) return "";
        int start = before.length();
        while (start > 0) {
            int cp = Character.codePointBefore(before, start);
            if (!Character.isLetter(cp) && Character.getType(cp) != Character.NON_SPACING_MARK) {
                break;
            }
            start -= Character.charCount(cp);
        }
        return before.subSequence(start, before.length()).toString();
    }

    private static final java.util.regex.Pattern MARKS = java.util.regex.Pattern.compile("\\p{M}+");

    static String normalize(String word) {
        String lowercase = Normalizer.normalize(word.toLowerCase(SPANISH), Normalizer.Form.NFC).replace("ñ", "\u0001");
        return MARKS.matcher(Normalizer.normalize(lowercase, Normalizer.Form.NFD))
                .replaceAll("").replace("\u0001", "ñ");
    }

    static String[] words() { return WORDS; }

    private SpanishWords() {}
}
