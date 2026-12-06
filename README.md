# GLauncher

Launcher para Android de **GTA III, Vice City y San Andreas** (versión de PC).

- No incluye ningún archivo de los juegos: eliges la carpeta de tu copia de PC y la app la copia a su almacenamiento (nombres en minúsculas, sin `.exe/.dll/.asi`).
- Menú hamburguesa para cambiar de juego (cada uno con su tema de color).
- Validador de archivos por juego.
- Renderer Vulkan 1.1 si el teléfono lo soporta, si no OpenGL ES (el motor recibe el flag `useVulkan`).
- Controles táctiles integrados (stick flotante, cámara por arrastre, A/B/X/Y, L1/R1, L2/R2, Start/Select).
- Soporte de mando (Xbox/PlayStation/genéricos): botones, sticks, gatillos y cruceta. Los controles táctiles se ocultan al usar mando y reaparecen al tocar la pantalla.

## Motores

El launcher carga una librería nativa por juego desde `app/src/main/jniLibs/arm64-v8a/`:

| Juego | Librería |
|---|---|
| San Andreas | `libglauncher_sa.so` |
| Vice City | `libglauncher_vc.so` |
| GTA III | `libglauncher_iii.so` |

Cada una debe exportar (ver `app/src/main/cpp/bridge.cpp`):

```c
int  glauncher_engine_run(const char* dataPath, ANativeWindow* window, int useVulkan, float resScale); // bloquea hasta salir
void glauncher_engine_stop(void);
void glauncher_engine_pad_button(int id, int down);   // ids en NativeBridge.kt
void glauncher_engine_pad_axis(int axis, float value);
```

Sin esas librerías el launcher funciona (selector, validación, ajustes) pero al pulsar Jugar muestra que falta el motor.

## Compilar

GitHub Actions compila el APK en cada push (`.github/workflows/build.yml`) y lo deja como artifact **GLauncher-debug-apk**. En local: `gradle :app:assembleDebug` con JDK 17, SDK 34 y NDK 26.1.
