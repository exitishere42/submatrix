# submatrix

A lightweight, frameless desktop audio spectrum analyser written in Java. It renders floating frequency bars directly on your desktop with no window border, no taskbar entry, always-on-top support, and per-bar peak-hold indicators.

## Features

- **Frameless Desktop Overlay**: Transparent background, always on top, freely draggable anywhere on your desktop.
- **PC-Sound Capture**: Native Windows WASAPI loopback and Linux PulseAudio/PipeWire monitor support (plus microphone/line-in fallback).
- **Bass-Weighted Spectrum**: 8192-point FFT starting at 12 Hz with a Red → Yellow → Green → White frequency gradient.
- **Per-Bar Peak Hold**: Smoothly decaying peak-hold indicator line above every bar.
- **Sub-Bass Labels**: Exact center frequency labels in Hz below every bar up to 150 Hz.
- **Context Menu**: Right-click to toggle Always-on-Top, lock position, switch bar count (`24`, `40`, `64`), or select audio source.

## Quick Install

### Windows (PowerShell)
```powershell
irm https://raw.githubusercontent.com/exitishere42/submatrix/main/install.bat -OutFile $env:TEMP\submatrix-install.bat; & $env:TEMP\submatrix-install.bat
```

### Linux (bash)
```bash
curl -fsSL https://raw.githubusercontent.com/exitishere42/submatrix/main/install.sh | bash
```

## Uninstall

- **Windows**: `irm https://raw.githubusercontent.com/exitishere42/submatrix/main/uninstall.bat -OutFile $env:TEMP\submatrix-uninstall.bat; & $env:TEMP\submatrix-uninstall.bat`
- **Linux**: `curl -fsSL https://raw.githubusercontent.com/exitishere42/submatrix/main/uninstall.sh | bash`

## Build from Source

Requires Java 21+ and Apache Maven:

```bash
mvn clean test package
java -jar target/submatrix-*-all.jar
```
