package com.aalezz.glauncher;

import android.os.Bundle;
import android.system.Os;
import android.view.WindowManager;

import org.libsdl.app.SDLActivity;

/**
 * Actividad de San Andreas: SDL2 abre la ventana y carga libmain.so (el port de PC compilado para Android).
 * El port se configura con variables de entorno, que se fijan aquí antes de que SDL arranque el juego.
 *
 * Este archivo no se compila con el launcher normal: tools/sa-android/build.sh lo copia a app/src/sa/java/ junto con
 * las clases Java de SDL2, solo cuando el port compiló bien.
 */
public class SaActivity extends SDLActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        try {
            String data = getIntent().getStringExtra("dataDir");
            String user = getIntent().getStringExtra("userDir");
            String renderer = getIntent().getStringExtra("renderer");
            if (data != null) Os.setenv("GTASA_DATA", data, true);
            if (user != null) {
                Os.setenv("GTASA_USER_DIR", user, true);
                Os.setenv("HOME", user, true);
            }
            // sin ventana de selección de renderer: lo elige el launcher (OpenGL ES 2 o Vulkan)
            Os.setenv("GTASA_PORT_SELECT", "skip", true);
            Os.setenv("GTASA_RENDERER", renderer != null ? renderer : "gles2", true);
            // el port cuenta lo que hace por stderr; sdl_main_android.c lo manda a logcat y a last-run.log
            Os.setenv("GTASA_PORT_TRACE", "1", true);
        } catch (Exception e) {
            // si falla, el port avisa de que no encuentra la carpeta del juego
        }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        super.onCreate(savedInstanceState);
    }

    @Override
    protected String[] getLibraries() {
        return new String[] { "SDL2", "main" };
    }
}
