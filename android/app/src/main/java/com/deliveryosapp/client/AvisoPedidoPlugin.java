package com.deliveryosapp.client;

import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;

/** La web pregunta por esta pieza (Capacitor.Plugins.AvisoPedido) para saber que la app sabe dibujar el aviso fijo. */
@CapacitorPlugin(name = "AvisoPedido")
public class AvisoPedidoPlugin extends Plugin {

    @PluginMethod
    public void info(PluginCall call) {
        JSObject r = new JSObject();
        r.put("version", 1);
        call.resolve(r);
    }

    @PluginMethod
    public void quitar(PluginCall call) {
        AvisoPedido.quitarTodos(getContext());
        call.resolve();
    }
}
