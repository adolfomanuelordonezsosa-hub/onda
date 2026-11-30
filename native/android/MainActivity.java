package com.adolfo.onda;

import android.os.Bundle;

import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {
    @Override
    public void onCreate(Bundle savedInstanceState) {
        // Plugin propio de Onda para leer la música y los videos del teléfono
        registerPlugin(OndaMediaPlugin.class);
        super.onCreate(savedInstanceState);
    }
}
