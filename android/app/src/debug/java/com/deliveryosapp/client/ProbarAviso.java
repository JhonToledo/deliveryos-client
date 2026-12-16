package com.deliveryosapp.client;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Base64;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/** Solo en la versión de pruebas: dibuja el aviso con datos mandados por adb (cada extra en base64 para no pelear con espacios y tildes). */
public class ProbarAviso extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        Map<String, String> datos = new HashMap<>();
        if (intent.getExtras() == null) return;
        for (String clave : intent.getExtras().keySet()) {
            String v = intent.getStringExtra(clave);
            if (v != null) datos.put(clave, new String(Base64.decode(v, Base64.DEFAULT), StandardCharsets.UTF_8));
        }
        AvisoPedido.mostrar(context, datos);
    }
}
