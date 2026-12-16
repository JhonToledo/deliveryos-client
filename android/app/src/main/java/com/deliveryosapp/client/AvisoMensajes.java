package com.deliveryosapp.client;

import androidx.annotation.NonNull;

import com.capacitorjs.plugins.pushnotifications.MessagingService;
import com.google.firebase.messaging.RemoteMessage;

/** Recibe las push. Las del aviso fijo (solo datos) se dibujan aquí; todo lo demás sigue igual, por el plugin de Capacitor. */
public class AvisoMensajes extends MessagingService {

    @Override
    public void onMessageReceived(@NonNull RemoteMessage mensaje) {
        if ("aviso_pedido".equals(mensaje.getData().get("type"))) {
            AvisoPedido.mostrar(getApplicationContext(), mensaje.getData());
            return;
        }
        super.onMessageReceived(mensaje);
    }
}
