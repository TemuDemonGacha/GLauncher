// Puente JNI: carga la librería del motor con dlopen y le pasa ventana, ruta de datos y entrada.
//
// Contrato que debe exportar cada libglauncher_<juego>.so (extern "C"):
//   int  glauncher_engine_run(const char* dataPath, ANativeWindow* window, int useVulkan, float resScale);
//        -> bloquea hasta que el juego termine; 0 = ok
//   void glauncher_engine_stop();
//   void glauncher_engine_pad_button(int id, int down);
//   void glauncher_engine_pad_axis(int axis, float value);

#include <jni.h>
#include <dlfcn.h>
#include <android/log.h>
#include <android/native_window_jni.h>
#include <atomic>
#include <mutex>
#include <string>
#include <thread>

#define TAG "GLauncher"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, TAG, __VA_ARGS__)

typedef int (*RunFn)(const char*, ANativeWindow*, int, float);
typedef void (*StopFn)();
typedef void (*PadButtonFn)(int, int);
typedef void (*PadAxisFn)(int, float);

namespace {
std::mutex g_mutex;
void* g_lib = nullptr;
RunFn g_run = nullptr;
StopFn g_stop = nullptr;
PadButtonFn g_padButton = nullptr;
PadAxisFn g_padAxis = nullptr;
ANativeWindow* g_window = nullptr;
std::thread g_thread;
std::atomic<bool> g_running{false};

// Debe llamarse con g_mutex tomado.
void shutdown() {
    if (g_running.load() && g_stop) g_stop();
    if (g_thread.joinable()) g_thread.join();
    g_running = false;
    g_run = nullptr; g_stop = nullptr; g_padButton = nullptr; g_padAxis = nullptr;
    if (g_window) { ANativeWindow_release(g_window); g_window = nullptr; }
    if (g_lib) { dlclose(g_lib); g_lib = nullptr; }
}
}  // namespace

extern "C" JNIEXPORT jstring JNICALL
Java_com_aalezz_glauncher_NativeBridge_start(JNIEnv* env, jobject, jstring engineLib, jstring dataPath,
                                             jobject surface, jboolean useVulkan, jfloat resScale) {
    std::lock_guard<std::mutex> lock(g_mutex);
    shutdown();

    if (!engineLib || !dataPath || !surface) {
        return env->NewStringUTF("Parámetros inválidos al iniciar el motor");
    }

    const char* lib = env->GetStringUTFChars(engineLib, nullptr);
    const char* data = env->GetStringUTFChars(dataPath, nullptr);
    if (!lib || !data) {
        if (lib) env->ReleaseStringUTFChars(engineLib, lib);
        if (data) env->ReleaseStringUTFChars(dataPath, data);
        return env->NewStringUTF("No se pudieron leer los parámetros del motor");
    }
    std::string soName = std::string("lib") + lib + ".so";
    std::string dataStr = data;
    env->ReleaseStringUTFChars(engineLib, lib);
    env->ReleaseStringUTFChars(dataPath, data);

    g_lib = dlopen(soName.c_str(), RTLD_NOW);
    if (!g_lib) {
        // dlerror() devuelve el mensaje UNA sola vez: una segunda llamada devuelve NULL
        // y construir un std::string con NULL provocaba un SIGSEGV (crasheo al pulsar Jugar).
        const char* e = dlerror();
        std::string err = std::string("No se pudo cargar ") + soName + ": " + (e ? e : "error desconocido");
        LOGE("%s", err.c_str());
        return env->NewStringUTF(err.c_str());
    }
    g_run = (RunFn)dlsym(g_lib, "glauncher_engine_run");
    g_stop = (StopFn)dlsym(g_lib, "glauncher_engine_stop");
    g_padButton = (PadButtonFn)dlsym(g_lib, "glauncher_engine_pad_button");
    g_padAxis = (PadAxisFn)dlsym(g_lib, "glauncher_engine_pad_axis");
    if (!g_run || !g_stop) {
        shutdown();
        return env->NewStringUTF("El motor no exporta glauncher_engine_run / glauncher_engine_stop");
    }

    g_window = ANativeWindow_fromSurface(env, surface);
    if (!g_window) {
        shutdown();
        return env->NewStringUTF("No se pudo obtener la ventana nativa");
    }

    g_running = true;
    int vk = useVulkan ? 1 : 0;
    float scale = resScale;
    ANativeWindow* win = g_window;
    RunFn run = g_run;
    g_thread = std::thread([run, dataStr, win, vk, scale]() {
        LOGI("Motor iniciado (vulkan=%d, escala=%.2f)", vk, scale);
        int rc = run(dataStr.c_str(), win, vk, scale);
        LOGI("Motor terminó con código %d", rc);
        g_running = false;
    });
    return nullptr;
}

extern "C" JNIEXPORT void JNICALL
Java_com_aalezz_glauncher_NativeBridge_stop(JNIEnv*, jobject) {
    std::lock_guard<std::mutex> lock(g_mutex);
    shutdown();
}

extern "C" JNIEXPORT void JNICALL
Java_com_aalezz_glauncher_NativeBridge_padButton(JNIEnv*, jobject, jint id, jboolean down) {
    std::lock_guard<std::mutex> lock(g_mutex);
    if (g_padButton && g_running.load()) g_padButton(id, down ? 1 : 0);
}

extern "C" JNIEXPORT void JNICALL
Java_com_aalezz_glauncher_NativeBridge_padAxis(JNIEnv*, jobject, jint axis, jfloat value) {
    std::lock_guard<std::mutex> lock(g_mutex);
    if (g_padAxis && g_running.load()) g_padAxis(axis, value);
}
