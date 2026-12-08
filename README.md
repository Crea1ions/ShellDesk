# ShellDesk

**A desktop-like Linux-inspired environment running on Android.**

ShellDesk aims to transform Android smartphones and tablets into versatile desktop environments, combining a multi-window interface, development tools, file management, networking utilities and AI integration.

Designed for both touchscreens and external peripherals, ShellDesk provides a desktop-style experience on Android devices, including support for physical keyboards and mice.

> **Status: Early development — V1**
>
> ShellDesk is an actively developed project. Features, interfaces and technical capabilities may change as development progresses.

---

## Overview

ShellDesk brings a desktop-inspired workspace to Android, with an interface designed to reproduce the clarity and precision of modern desktop environments.

The application provides an internal window management system, a fixed frosted-glass workspace sidebar with an integrated application menu, and a collection of responsive integrated tools.

It is designed to work across different Android form factors, from smartphones in portrait mode to tablets and external displays, with support for touch, mouse and physical keyboard input.

### Main Features

#### Desktop Environment & Window Manager
- Unified desktop UI built around a shared design system (light and dark themes, custom accent colors, refined surfaces and hairline borders).
- Fixed vertical frosted-glass sidebar combining virtual workspace switching (`1–4`), active window tab switching, user-pinned launcher shortcuts, and the application menu button at the bottom.
- Floating and maximized application windows aligned cleanly with the sidebar, featuring left-aligned window controls (close, minimize, maximize/restore), double-tap/double-click titlebar maximization, and 8-direction edge/corner resizing.
- Automatic maximization on compact smartphone screens (`< 600dp`) with optional restoration to floating mode, and multi-window support with isolated state for **Files**, **Terminal**, and **Text Editor**.
- Responsive window layouts (`COMPACT`, `MEDIUM`, `EXPANDED`) that reorganize toolbars, side panels, and grids as windows are resized.
- Physical keyboard shortcuts: `Alt+Tab` (cycle windows), `Ctrl+W` (close active window), `Ctrl+M` (minimize), `Ctrl+1..4` (switch virtual desktop), `Ctrl+F` (contextual file search), `Ctrl+S` (save), and `Esc` (dismiss overlays/search).

#### Terminal
- Integrated command-line interface with multi-window isolated shell sessions.
- Android system shell integration (`/system/bin/sh`) with command history, tab completion, `Ctrl+C` interruption, and `Ctrl+L` clear.
- Built-in development, archive, and networking utilities (`git`, `rg`, `diff`, `sqlite3`, `xxd`, `strings`, `curl`, `jq`, `dig`, `nc`, `ss`, `http`, `ollama`, `llm`).

#### File Manager
- Integrated file browser with multi-window support and list/grid views.
- Clean, uncluttered workspace with contextual per-window search triggered automatically on keyboard input (or `Ctrl+F`, plus a toolbar search button for touch devices).
- File and directory management, copy/cut/paste, `.zip` compression/extraction, and `.deb` inspection/installation via right-click or touch long-press menus.

#### Development Tools
- Lightweight code editor.
- Multi-tab editing.
- Syntax-oriented editing features.
- Search and Git integration.
- Shell script support.
- Git operations.

#### Networking and Remote Access
- SSH connectivity.
- Remote server interaction.
- VNC-related remote desktop functionality.
- HTTP networking capabilities.

Remote Linux environments can provide access to tools and applications that cannot run natively within Android's application sandbox.

#### AI Integration
- AI assistant interface.
- External AI provider integration.
- Experimental local AI inference capabilities.

Local inference capabilities depend on the device hardware and the availability of compatible models.

#### Additional Applications
- Integrated web browser.
- Text editor.
- Image viewer (read-only).
- System information and monitoring.
- Application settings and customization.

---

## Technical Architecture

ShellDesk is developed natively for Android using Kotlin and modern Android development technologies.

| Component | Technology |
|---|---|
| Programming language | Kotlin |
| UI framework | Jetpack Compose |
| Architecture | MVVM |
| Build system | Gradle |
| Database | Room |
| Asynchronous operations | Kotlin Coroutines |
| Networking | OkHttp |
| SSH | JSch |
| Git integration | JGit |
| Archive handling | Apache Commons Compress, XZ and Zstandard |
| Local AI | llama.cpp Android integration |

The application follows Android platform restrictions and operates within the Android application sandbox.

**Important:** ShellDesk is not a full Linux distribution, Android replacement or native Linux desktop compositor. Its desktop environment is implemented inside the Android application.

The integrated terminal uses the Android system shell. Remote Linux environments can be accessed through networking and remote desktop technologies.

---

## Compatibility

ShellDesk targets Android devices with different screen sizes and input configurations.

| Requirement | Minimum / Target |
|---|---|
| Minimum Android version | Android 7.0 (API 24) |
| Target Android version | Android 16 (API 36) |
| Device types | Smartphones and tablets |
| Touchscreen | Supported |
| Physical keyboard | Supported |
| External mouse | Supported |

Initial testing has been performed on:
- An Android smartphone.
- Samsung Galaxy Tab A8.

Both touchscreen interaction and external keyboard and mouse input have been tested successfully.

Compatibility with other Android devices remains to be evaluated.

---

## Building from Source

### Requirements

To build and test ShellDesk locally, you need:

- Linux, macOS or Windows with a suitable development environment.
- JDK 17 or newer to build the application.
- JDK 21 to run the complete test suite, including Robolectric tests.
- Android SDK.
- Android SDK Platform 36.1.
- Android Build Tools 36.0.0.
- Internet connection for Gradle dependency resolution.

Android Studio is optional. The project can be built directly from the command line using the included Gradle Wrapper.

**Note:** JDK 17 is sufficient for building the application. JDK 21 is required to execute the complete test suite.

### Clone the Repository

```bash
git clone https://github.com/Crea1ions/ShellDesk.git
cd ShellDesk
```

### Configure the Android SDK

Make sure your Android SDK location is available through the `ANDROID_HOME` environment variable.

For example, on Linux:

```bash
export ANDROID_HOME="$HOME/Android/Sdk"
export ANDROID_SDK_ROOT="$ANDROID_HOME"
```

Install the required SDK components:

```bash
sdkmanager --install \
  "platforms;android-36.1" \
  "build-tools;36.0.0" \
  "platform-tools"
```

### Build the Debug APK

Make the Gradle Wrapper executable if necessary:

```bash
chmod +x gradlew
```

Build the application:

```bash
./gradlew assembleDebug
```

The generated APK will be available at:

```text
app/build/outputs/apk/debug/app-debug.apk
```

### Running Tests

The complete test suite requires JDK 21 because Robolectric tests run on Java 21.

On Linux, configure the Java environment before running the tests:

```bash
export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
export PATH="$JAVA_HOME/bin:$PATH"
```

Run all unit and Robolectric tests:

```bash
./gradlew :app:testDebugUnitTest
```

Build the application:

```bash
./gradlew assembleDebug
```

### Install on an Android Device

Enable USB debugging on your Android device and connect it to your computer.

Check the connection:

```bash
adb devices
```

Install ShellDesk:

```bash
adb install --no-streaming -r app/build/outputs/apk/debug/app-debug.apk
```

---

## Project Structure

The project follows a modular Android application structure.

```text
ShellDesk/
├── app/
│   ├── src/
│   │   └── main/
│   │       ├── java/
│   │       ├── res/
│   │       └── AndroidManifest.xml
│   └── build.gradle.kts
├── gradle/
│   └── wrapper/
├── build.gradle.kts
├── settings.gradle.kts
├── gradle.properties
└── README.md
```

The application source code contains the desktop interface, integrated applications, system interactions and supporting services.

---

## Roadmap

ShellDesk is under active development. The following areas represent ongoing and planned improvements.

- [x] Redesign desktop UI/UX with a shared design system, fixed frosted-glass sidebar, aligned windows, and responsive app layouts.
- [x] Improve window management (8-direction resizing, multi-instance core apps, single-click z-index stacking, keyboard shortcuts).
- [ ] Expand terminal capabilities and command-line utilities.
- [ ] Improve file management and filesystem integration.
- [ ] Expand code editor functionality.
- [ ] Improve SSH and remote desktop integration.
- [ ] Develop local AI inference capabilities.
- [ ] Improve tablet and external peripheral support.
- [ ] Optimize performance and memory consumption.
- [ ] Improve application stability and Android compatibility.

This roadmap is subject to change as development progresses.

---

## Development Status

ShellDesk is currently an early-stage project.

The first version has been successfully built and installed on physical Android devices, including a smartphone and a Samsung Galaxy Tab A8.

Development is ongoing, and not all planned features should be considered complete or production-ready.

---

## License

License information will be added.

---

**ShellDesk — Bringing a desktop-inspired experience to Android.**