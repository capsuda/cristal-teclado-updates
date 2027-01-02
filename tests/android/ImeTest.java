package com.cristalteclado.android;

import android.text.InputType;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.BaseInputConnection;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
@Config(sdk = {24, 35})
public class ImeTest {
    private CristalIme ime;
    private BaseInputConnection connection;
    private View keyboard;
    private EditorInfo editor;

    @Before public void setup() {
        ReflectionHelpers.setStaticField(UpdateChannel.class, "nextProfileCheck", Long.MAX_VALUE);
        ime = Robolectric.buildService(CristalIme.class).create().get();
        connection = new BaseInputConnection(new EditText(ime), true);
        ReflectionHelpers.setField(ime, "mStartedInputConnection", connection);
        editor = new EditorInfo();
        ReflectionHelpers.setField(ime, "mInputEditorInfo", editor);
        editor.inputType = InputType.TYPE_CLASS_TEXT;
        ime.onStartInput(editor, false);
        keyboard = ime.onCreateInputView();
        ime.onStartInputView(editor, false);
    }

    @After public void close() {
        if (ime != null) ime.onDestroy();
    }

    private View find(View view, String description) {
        if (description.equals(view.getContentDescription())) return view;
        if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                View result = find(group.getChildAt(i), description);
                if (result != null) return result;
            }
        }
        return null;
    }

    private void tap(String... keys) {
        for (String key : keys) {
            View button = find(keyboard, key);
            assertNotNull(key, button);
            assertTrue(button.performClick());
        }
    }

    private String text() { return connection.getEditable().toString(); }

    @Test public void correctUndoAndKeepOriginal() {
        tap("h", "l", "o", "a", "Espacio");
        assertEquals("hola ", text());
        tap("Borrar");
        assertEquals("hloa", text());
        tap("Espacio");
        assertEquals("hloa ", text());
    }

    @Test public void switchInputClasses() {
        editor.inputType = InputType.TYPE_CLASS_PHONE;
        ime.onStartInputView(editor, true);
        tap("+", "1", "2", "#", "*");
        assertEquals("+12#*", text());
        editor.inputType = InputType.TYPE_CLASS_TEXT;
        ime.onStartInputView(editor, true);
        tap("ñ");
        assertEquals("+12#*ñ", text());
    }

    @Test public void privateField() {
        editor.inputType = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD;
        ime.onStartInputView(editor, true);
        assertNull(find(keyboard, "Dictar"));
        assertNull(find(keyboard, "Emojis"));
        tap("h", "l", "o", "a", "Espacio");
        assertEquals("hloa ", text());
    }

    @Test public void wordInterior() {
        connection.commitText("hloas", 1);
        connection.setSelection(4, 4);
        tap("Espacio");
        assertEquals("hloa s", text());
    }

    @Test public void deleteSelection() {
        connection.commitText("hola mundo", 1);
        connection.setSelection(4, 10);
        tap("Borrar");
        assertEquals("hola", text());
    }

    @Test public void signedDecimal() {
        editor.inputType = InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_SIGNED
                | InputType.TYPE_NUMBER_FLAG_DECIMAL;
        ime.onStartInputView(editor, true);
        tap("-", "1", ".", "5");
        assertEquals("-1.5", text());
    }

    @Test public void deleteGrapheme() {
        connection.commitText("a👨‍👩‍👧‍👦", 1);
        tap("Borrar");
        assertEquals("a", text());
        for (String glyph : new String[]{"👍🏽", "🇪🇸", "👩🏽‍💻", "❤️", "🏳️‍🌈"}) {
            connection.commitText(glyph, 1);
            tap("Borrar");
            assertEquals(glyph, "a", text());
        }
        connection.commitText("n\u0303", 1);
        tap("Borrar");
        assertEquals("a", text());
    }

    @Test public void englishLayout() {
        new KeyboardPrefs(ime).select(KeyboardPrefs.Language.EN);
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        assertNull(find(keyboard, "ñ"));
        tap("h", "l", "e", "l", "o", "Espacio");
        assertEquals("hello ", text());
    }

    @Test public void emailDoesNotCorrect() {
        editor.inputType = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS;
        ime.onStartInputView(editor, true);
        tap("h", "l", "o", "a", "Espacio");
        assertEquals("hloa ", text());
    }

    @Test public void contextualEmoji() {
        tap("h", "o", "l", "a");
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper())
                .idleFor(java.time.Duration.ofMillis(50));
        tap("👋");
        assertEquals("👋 ", text());
    }

    @Test public void emojiSheets() {
        EmojiCatalog catalog = new EmojiCatalog(ime);
        assertEquals(9, catalog.groups.size());
        for (EmojiCatalog.Group group : catalog.groups) {
            assertNotNull(catalog.get(group.icon));
            for (EmojiCatalog.Entry entry : group.entries) {
                assertNotNull(entry.glyph, catalog.picture(entry));
            }
        }
    }

    @Test public void doubleSpace() {
        new KeyboardPrefs(ime).set(KeyboardPrefs.Flag.DOUBLE_SPACE, true);
        tap("h", "o", "l", "a", "Espacio", "Espacio");
        assertEquals("hola. ", text());
    }

    @Test public void cursorDragDoesNotTypeSpace() {
        View space = find(keyboard, "Espacio");
        float distance = Ui.dp(ime, 15);
        int[] actions = {0, 2, 2, 1};
        float[] x = {1, distance, 1, 1};
        for (int i = 0; i < actions.length; i++) {
            android.view.MotionEvent event = android.view.MotionEvent.obtain(1, i + 1, actions[i], x[i], 1, 0);
            space.dispatchTouchEvent(event);
            event.recycle();
        }
        assertEquals("", text());
    }

    @Test public void privateRepliesAndDictionary() {
        KeyboardPrefs prefs = new KeyboardPrefs(ime);
        prefs.saveReply(KeyboardPrefs.Language.ES, 0, "Voy llegando");
        prefs.saveWord(KeyboardPrefs.Language.ES, "Cristalito", true);
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        tap("Respuestas");
        assertNotNull(find(keyboard, "Voy llegando"));
        editor.imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING;
        ime.onStartInputView(editor, false);
        tap("Respuestas");
        assertNull(find(keyboard, "Voy llegando"));
        assertNotNull(find(keyboard, "Sí"));
        tap("c", "r", "i");
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(60));
        assertNull(find(keyboard, "Cristalito"));
    }

    @Test public void punctuationAfterCompletion() {
        tap("h", "o", "l");
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(60));
        tap("hola", "Números", ",");
        assertEquals("hola,", text());
    }

    @Test public void ignoreStaleCompletion() {
        tap("h", "o", "l");
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(60));
        connection.commitText("x", 1);
        tap("hola");
        assertEquals("holx", text());
    }

    @Test public void launchSettings() {
        try (var controller = Robolectric.buildActivity(SetupActivity.class).setup()) {
            assertNotNull(controller.get().findViewById(android.R.id.content));
        }
    }

    @Test public void recentEmojiDeletion() {
        var settings = Ui.settings(ime);
        EmojiRecents.remember(settings, "😃");
        EmojiRecents.remember(settings, "👏");
        EmojiRecents.remember(settings, "😃");
        assertEquals(java.util.List.of("😃", "👏"), EmojiRecents.read(settings));
        EmojiRecents.clear(settings);
        assertTrue(EmojiRecents.read(settings).isEmpty());
    }

    @Test public void agreementRequiresTap() {
        connection.commitText("Buenas ", 1);
        tap("n", "o", "c", "h", "e");
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(60));
        assertEquals("Buenas noche", text());
        tap("noches");
        assertEquals("Buenas noches ", text());
    }

    @Test public void sensitiveClipboard() {
        android.content.ClipData clip = android.content.ClipData.newPlainText("test", "example");
        android.os.PersistableBundle extras = new android.os.PersistableBundle();
        extras.putBoolean(android.content.ClipDescription.EXTRA_IS_SENSITIVE, true);
        clip.getDescription().setExtras(extras);
        ime.getSystemService(android.content.ClipboardManager.class).setPrimaryClip(clip);
        assertNull(ClipboardItems.copied(ime));
    }

    @Test public void customAction() {
        int[] action = {-1};
        BaseInputConnection target = new BaseInputConnection(new EditText(ime), true) {
            @Override public boolean performEditorAction(int id) { action[0] = id; return true; }
        };
        ReflectionHelpers.setField(ime, "mStartedInputConnection", target);
        editor.actionLabel = "Confirmar";
        editor.actionId = 123;
        ime.onStartInputView(editor, true);
        tap("Confirmar");
        assertEquals(123, action[0]);
    }
}
