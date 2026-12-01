// The Windows package uses a separate launcher class.
package com.interviewai.desktop;

// Bridges the packaged executable to the JavaFX application entry point.
public final class DesktopLauncher {

    // The launcher is used through its static entry point.
    private DesktopLauncher() {}

    // Pass startup arguments through unchanged to the application.
    public static void main(String[] args) {
        DesktopApplication.main(args);
    }
}
