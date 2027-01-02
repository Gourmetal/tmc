/*
 * Android stdout/stderr bridge. Lines are copied to logcat and to a
 * diagnostic file. Try the public Downloads folder first; if Android
 * storage permissions or mounts prevent that, keep a copy in the app's
 * writable working directory as a fallback.
 */
#ifdef __ANDROID__
#include <android/log.h>
#include <pthread.h>
#include <stdio.h>
#include <string.h>
#include <unistd.h>

static int sPipe[2] = { -1, -1 };

static FILE* OpenDiagnosticFile(void) {
    FILE* f = fopen("/sdcard/Download/picori-diagnostic.log", "w");
    if (!f) f = fopen("/storage/emulated/0/Download/picori-diagnostic.log", "w");
    if (!f) f = fopen("picori-diagnostic.log", "w");
    if (f) {
        fprintf(f, "Project Picori Android diagnostic log\n");
        fflush(f);
        __android_log_write(ANDROID_LOG_INFO, "tmc", "Diagnostic file opened successfully.");
    } else {
        __android_log_write(ANDROID_LOG_ERROR, "tmc", "Could not open diagnostic file in Downloads or app data directory.");
    }
    return f;
}

static void* LogPumpThread(void* arg) {
    (void)arg;
    char buf[1024];
    size_t fill = 0;
    FILE* trace = OpenDiagnosticFile();
    for (;;) {
        ssize_t n = read(sPipe[0], buf + fill, sizeof(buf) - 1 - fill);
        if (n <= 0) break;
        fill += (size_t)n;
        buf[fill] = '\0';
        char* start = buf;
        for (;;) {
            char* nl = strchr(start, '\n');
            if (!nl) break;
            *nl = '\0';
            if (*start) {
                __android_log_write(ANDROID_LOG_INFO, "tmc", start);
                if (trace) { fprintf(trace, "%s\n", start); fflush(trace); }
            }
            start = nl + 1;
        }
        fill = strlen(start);
        memmove(buf, start, fill + 1);
        if (fill >= sizeof(buf) - 2) {
            __android_log_write(ANDROID_LOG_INFO, "tmc", buf);
            if (trace) { fprintf(trace, "%s\n", buf); fflush(trace); }
            fill = 0;
        }
    }
    if (trace) fclose(trace);
    return NULL;
}

void Port_AndroidLog_Init(void) {
    if (sPipe[0] >= 0) return;
    if (pipe(sPipe) != 0) {
        __android_log_write(ANDROID_LOG_ERROR, "tmc", "Could not create diagnostic log pipe.");
        return;
    }
    pthread_t t;
    if (pthread_create(&t, NULL, LogPumpThread, NULL) != 0) {
        __android_log_write(ANDROID_LOG_ERROR, "tmc", "Could not start diagnostic log thread.");
        close(sPipe[0]); close(sPipe[1]);
        sPipe[0] = sPipe[1] = -1;
        return;
    }
    pthread_detach(t);
    setvbuf(stdout, NULL, _IOLBF, 0);
    setvbuf(stderr, NULL, _IONBF, 0);
    if (dup2(sPipe[1], STDOUT_FILENO) < 0 || dup2(sPipe[1], STDERR_FILENO) < 0) {
        __android_log_write(ANDROID_LOG_ERROR, "tmc", "Could not redirect stdout/stderr to diagnostic logger.");
        return;
    }
    fprintf(stderr, "[android] stderr -> logcat bridge active\n");
}
#else
void Port_AndroidLog_Init(void) {}
#endif
