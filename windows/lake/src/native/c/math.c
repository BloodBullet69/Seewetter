/* The functions for float as the JVM has them, computed in double and then rounded, so that native pictures are the
 * same to the pixel. The double ones are those of Windows' own ucrtbase.dll, much faster than the x87 code of mingw. */
typedef double (*one)(double);
typedef double (*two)(double, double);
__declspec(dllimport) void *__stdcall LoadLibraryA(const char *);
__declspec(dllimport) void *__stdcall GetProcAddress(void *, const char *);

static one sine, cosine, exponential, cube_root;
static two power;

__attribute__((constructor)) static void load(void) {
    void *windows = LoadLibraryA("ucrtbase.dll");
    sine = (one)GetProcAddress(windows, "sin");
    cosine = (one)GetProcAddress(windows, "cos");
    exponential = (one)GetProcAddress(windows, "exp");
    cube_root = (one)GetProcAddress(windows, "cbrt");
    power = (two)GetProcAddress(windows, "pow");
}

float sinf(float x) { return (float)sine(x); }
float cosf(float x) { return (float)cosine(x); }
float expf(float x) { return (float)exponential(x); }
float cbrtf(float x) { return (float)cube_root(x); }
float powf(float x, float y) { return (float)power(x, y); }
float hypotf(float x, float y) { return (float)__builtin_sqrt((double)x * x + (double)y * y); }
double pow(double x, double y) { return power(x, y); }
