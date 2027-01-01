package com.cristalteclado.android;

import android.Manifest;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.os.Build;
import android.os.Bundle;
import android.os.ResultReceiver;
import android.speech.RecognizerIntent;
import android.widget.Toast;

import java.util.ArrayList;

public final class VoiceActivity extends Activity {
    private AudioManager audio;
    private boolean routed;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (state != null) return;
        if (getIntent().getBooleanExtra("bluetooth", false) && Build.VERSION.SDK_INT >= 31
                && checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)
                        != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT}, 1);
        } else recognize();
    }

    @Override public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(request, permissions, results);
        recognize();
    }

    private void recognize() {
        routeBluetooth();
        Intent voice = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, getIntent().getStringExtra("language"))
                .putExtra(RecognizerIntent.EXTRA_PROMPT, "Dictado de Cristal Teclado");
        try {
            startActivityForResult(voice, 2);
        } catch (ActivityNotFoundException absent) {
            Toast.makeText(this, "Instala o activa un servicio de reconocimiento de voz",
                    Toast.LENGTH_LONG).show();
            finish();
        }
    }

    private void routeBluetooth() {
        if (!getIntent().getBooleanExtra("bluetooth", false)) return;
        audio = getSystemService(AudioManager.class);
        try {
            if (Build.VERSION.SDK_INT >= 31) {
                for (AudioDeviceInfo device : audio.getAvailableCommunicationDevices()) {
                    if (device.getType() == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
                            || device.getType() == AudioDeviceInfo.TYPE_BLE_HEADSET) {
                        routed = audio.setCommunicationDevice(device);
                        break;
                    }
                }
            } else if (audio.isBluetoothScoAvailableOffCall()) {
                for (AudioDeviceInfo device : audio.getDevices(AudioManager.GET_DEVICES_INPUTS)) {
                    if (device.getType() == AudioDeviceInfo.TYPE_BLUETOOTH_SCO) {
                        audio.startBluetoothSco();
                        routed = true;
                        break;
                    }
                }
            }
        } catch (SecurityException unavailable) {
            routed = false;
        }
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != 2) return;
        if (result == RESULT_OK && data != null) {
            ArrayList<String> phrases = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
            ResultReceiver receiver = getIntent().getParcelableExtra("receiver");
            if (receiver != null && phrases != null && !phrases.isEmpty()) {
                Bundle response = new Bundle();
                response.putString("text", phrases.get(0));
                receiver.send(RESULT_OK, response);
            }
        }
        finish();
    }

    @Override protected void onDestroy() {
        if (routed) {
            if (Build.VERSION.SDK_INT >= 31) audio.clearCommunicationDevice();
            else audio.stopBluetoothSco();
        }
        super.onDestroy();
    }
}
