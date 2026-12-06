import AppKit

// The qualification process uses a disposable, named bundle with a real foreground window.
let evidence = URL(fileURLWithPath: CommandLine.arguments[1], isDirectory: true)
try String(ProcessInfo.processInfo.processIdentifier).write(to: evidence.appendingPathComponent("window.pid"),
                                                            atomically: true, encoding: .utf8)
let app = NSApplication.shared
app.setActivationPolicy(.regular)
let window = NSWindow(contentRect: NSRect(x: 0, y: 0, width: 360, height: 130),
                      styleMask: [.titled, .closable], backing: .buffered, defer: false)
window.title = "Neitzel core fixture"
window.center()
DispatchQueue.main.async {
    window.makeKeyAndOrderFront(nil)
    app.activate()
}
Timer.scheduledTimer(withTimeInterval: 0.1, repeats: true) { timer in
    if NSWorkspace.shared.frontmostApplication?.processIdentifier == ProcessInfo.processInfo.processIdentifier,
       window.isKeyWindow {
        try? "Frontmost test window".write(to: evidence.appendingPathComponent("window.ready"),
                                           atomically: true, encoding: .utf8)
        timer.invalidate()
    }
}
Timer.scheduledTimer(withTimeInterval: 30, repeats: false) { _ in app.terminate(nil) }
app.run()
