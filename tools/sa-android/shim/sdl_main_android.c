/* Punto de entrada de SDL para el port de GTA San Andreas en Android.
 *
 * SDLActivity carga libmain.so y llama a SDL_main(). El port (osw_linux.cpp) tiene un main() normal, así que esto
 * solo lo llama. Además, como en Android stderr no llega a ningún sitio, lo redirige a logcat y a un archivo
 * (<GTASA_USER_DIR>/last-run.log), y deja un marcador (running.marker) que se borra si el juego termina bien: si el
 * launcher lo encuentra al volver, sabe que el juego se cerró de golpe y enseña las últimas líneas del registro.
 *
 * Se copia a port/linux/ al compilar (tools/sa-android/build.sh). */
#include <android/log.h>
#include <pthread.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/stat.h>
#include <unistd.h>

/* la cabecera de compatibilidad del port renombra estas llamadas: aquí se quieren las de verdad */
#undef fopen
#undef mkdir
#undef chdir
#undef getcwd

extern int main(int argc, char **argv);

static int g_pipe[2] = {-1, -1};
static FILE *g_log = NULL;

static void *pump_stderr(void *unused)
{
    char line[2048];
    FILE *in = fdopen(g_pipe[0], "r");
    (void)unused;
    if (!in)
        return NULL;
    while (fgets(line, sizeof(line), in)) {
        __android_log_write(ANDROID_LOG_INFO, "GTASA", line);
        if (g_log) {
            fputs(line, g_log);
            fflush(g_log);
        }
    }
    return NULL;
}

__attribute__((visibility("default"))) int SDL_main(int argc, char **argv)
{
    const char *user = getenv("GTASA_USER_DIR");
    char marker[1100];
    pthread_t thread;
    int rc;

    marker[0] = '\0';
    if (user && *user) {
        char path[1100];
        FILE *flag;
        mkdir(user, 0755);
        snprintf(path, sizeof(path), "%s/last-run.log", user);
        g_log = fopen(path, "w");
        snprintf(marker, sizeof(marker), "%s/running.marker", user);
        flag = fopen(marker, "w");
        if (flag)
            fclose(flag);
    }
    if (pipe(g_pipe) == 0) {
        dup2(g_pipe[1], 1);
        dup2(g_pipe[1], 2);
        setvbuf(stdout, NULL, _IOLBF, 0);
        setvbuf(stderr, NULL, _IOLBF, 0);
        if (pthread_create(&thread, NULL, pump_stderr, NULL) == 0)
            pthread_detach(thread);
    }

    fprintf(stderr, "GLauncher: arrancando el port de GTA SA\n");
    rc = main(argc, argv);
    fprintf(stderr, "GLauncher: el juego terminó con código %d\n", rc);
    fflush(stderr);
    fflush(stdout);
    usleep(150000); /* tiempo para que el hilo vuelque el final del registro */
    if (marker[0])
        remove(marker); /* terminó bien: sin marcador, el launcher no avisa de nada */
    return rc;
}
