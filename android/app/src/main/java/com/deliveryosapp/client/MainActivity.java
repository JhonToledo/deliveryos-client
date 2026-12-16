package com.deliveryosapp.client;

import android.os.Bundle;

import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {
    @Override
    public void onCreate(Bundle savedInstanceState) {
        registerPlugin(AvisoPedidoPlugin.class);
        super.onCreate(savedInstanceState);
    }
}
