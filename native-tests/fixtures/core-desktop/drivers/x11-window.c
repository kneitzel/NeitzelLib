#include <X11/Xatom.h>
#include <X11/Xlib.h>
#include <X11/Xutil.h>
#include <stdio.h>
#include <string.h>
#include <unistd.h>

/* A real mapped client window on the disposable X server. */
static Window create_window(Display *display, Window root, int left, char *class_name) {
    Window window = XCreateSimpleWindow(display, root, left, 20, 200, 80, 1, 0, 0xeeeeee);
    XClassHint hint = {"qualification", class_name};
    XSetClassHint(display, window, &hint);
    const char title[] = "Proof Gr\303\274\303\237";
    XChangeProperty(display, window, XInternAtom(display, "_NET_WM_NAME", False),
                    XInternAtom(display, "UTF8_STRING", False), 8, PropModeReplace,
                    (const unsigned char *)title, (int)strlen(title));
    unsigned long pid = (unsigned long)getpid();
    XChangeProperty(display, window, XInternAtom(display, "_NET_WM_PID", False), XA_CARDINAL,
                    32, PropModeReplace, (const unsigned char *)&pid, 1);
    XMapRaised(display, window);
    return window;
}

/* Acts as the minimal EWMH publisher on the isolated Xvfb screen. */
int main(int argc, char **argv) {
    Display *display = XOpenDisplay(NULL);
    if (!display) return 1;

    Window root = DefaultRootWindow(display);
    Window windows[] = {
        create_window(display, root, 20, "QualifiedProbe"),
        create_window(display, root, 260, "SecondProbe")
    };
    Window focused = windows[0];
    XSetInputFocus(display, focused, RevertToParent, CurrentTime);
    if (argc == 2 && strcmp(argv[1], "stale") == 0) {
        /* Leave a stale ID in the list to force delivery of BadWindow to the JNA callback. */
        XDestroyWindow(display, windows[1]);
    }
    XChangeProperty(display, root, XInternAtom(display, "_NET_ACTIVE_WINDOW", False),
                    XA_WINDOW, 32, PropModeReplace, (const unsigned char *)&focused, 1);
    XChangeProperty(display, root, XInternAtom(display, "_NET_CLIENT_LIST", False),
                    XA_WINDOW, 32, PropModeReplace, (const unsigned char *)windows, 2);
    XSync(display, False);
    Window current;
    int revert;
    XGetInputFocus(display, &current, &revert);
    if (current != focused) return 2;

    printf("%lu\n", focused);
    fflush(stdout);
    (void)getchar();
    XCloseDisplay(display);
    return 0;
}
