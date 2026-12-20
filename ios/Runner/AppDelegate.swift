import Flutter
import UIKit
import WidgetKit

@main
@objc class AppDelegate: FlutterAppDelegate {
  override func application(
    _ application: UIApplication,
    didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]?
  ) -> Bool {
    GeneratedPluginRegistrant.register(with: self)
    if #available(iOS 17.0, *), let vc = window?.rootViewController as? FlutterViewController {
      let channel = FlutterMethodChannel(name: "fr.retours/demo", binaryMessenger: vc.binaryMessenger)
      channel.setMethodCallHandler { call, result in
        guard call.method == "save", let frames = call.arguments as? String else {
          result(FlutterMethodNotImplemented)
          return
        }
        let defaults = UserDefaults(suiteName: "group.fr.retours.dernierMetro")
        defaults?.set(frames, forKey: "frames")
        defaults?.set(0, forKey: "index")
        WidgetCenter.shared.reloadTimelines(ofKind: "MetroWidget")
        result(nil)
      }
    }
    return super.application(application, didFinishLaunchingWithOptions: launchOptions)
  }
}
