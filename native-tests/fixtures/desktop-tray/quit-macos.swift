import AppKit

guard CommandLine.arguments.count == 2, let pid = pid_t(CommandLine.arguments[1]),
      let app = NSRunningApplication(processIdentifier: pid), app.terminate() else {
    fatalError("macOS would not deliver Quit to the fixture process")
}
