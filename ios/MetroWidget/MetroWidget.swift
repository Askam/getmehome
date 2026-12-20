import AppIntents
import SwiftUI
import WidgetKit

private let shared = UserDefaults(suiteName: "group.fr.retours.dernierMetro")!
private func frames() -> [[String: String]] {
    let json = shared.string(forKey: "frames") ?? "[]"
    return (try? JSONDecoder().decode([[String: String]].self, from: Data(json.utf8))) ?? []
}

struct AdvanceIntent: AppIntent {
    static var title: LocalizedStringResource = "Avancer de cinq minutes"
    func perform() async throws -> some IntentResult {
        shared.set((shared.integer(forKey: "index") + 1) % max(1, frames().count), forKey: "index")
        WidgetCenter.shared.reloadTimelines(ofKind: "MetroWidget")
        return .result()
    }
}

struct SwitchIntent: AppIntent {
    static var title: LocalizedStringResource = "Changer de vue"
    func perform() async throws -> some IntentResult {
        shared.set(!shared.bool(forKey: "near"), forKey: "near")
        WidgetCenter.shared.reloadTimelines(ofKind: "MetroWidget")
        return .result()
    }
}

struct Snapshot: TimelineEntry {
    let date = Date()
    let data: [String: String]
    let near: Bool
}

struct Provider: TimelineProvider {
    func placeholder(in context: Context) -> Snapshot {
        Snapshot(data: ["home": "Mairie de Montrouge", "title": "Pars dans 37 min",
                        "time": "23:30", "route": "M9 → M4 · Départ conseillé 00:07"], near: false)
    }
    func current() -> Snapshot {
        let list = frames()
        let index = shared.integer(forKey: "index")
        return Snapshot(data: list.indices.contains(index) ? list[index] : [:],
                        near: shared.bool(forKey: "near"))
    }
    func getSnapshot(in context: Context, completion: @escaping (Snapshot) -> Void) {
        completion(context.isPreview ? placeholder(in: context) : current())
    }
    func getTimeline(in context: Context, completion: @escaping (Timeline<Snapshot>) -> Void) {
        completion(Timeline(entries: [current()], policy: .never))
    }
}

@main
struct MetroWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: "MetroWidget", provider: Provider()) { entry in
            let d = entry.data
            VStack(alignment: .leading, spacing: 5) {
                HStack {
                    Text(d[entry.near ? "station" : "home"] ?? "Dernier Métro").bold()
                    Spacer()
                    Text("DÉMO " + (d["time"] ?? ""))
                }.font(.caption)
                Text(d[entry.near ? "next" : "title"] ?? "Ouvre Dernier Métro")
                    .font(.title2.bold()).foregroundStyle(Color(red: 0.87, green: 1, blue: 0.42))
                Text(d[entry.near ? "last" : "route"] ?? "Lance la démo pour commencer").font(.footnote)
                if !d.isEmpty {
                    HStack {
                        Button(intent: SwitchIntent()) { Text(entry.near ? "Retour" : "À proximité") }
                        Spacer()
                        Button(intent: AdvanceIntent()) { Label("+5 min", systemImage: "arrow.clockwise") }
                    }.font(.caption).buttonStyle(.bordered)
                }
            }
            .foregroundStyle(.white).lineLimit(1).minimumScaleFactor(0.7)
            .containerBackground(for: .widget) { Color(red: 0.07, green: 0.1, blue: 0.2) }
        }
        .configurationDisplayName("Dernier Métro")
        .description("Simule le dernier trajet pour rentrer.")
        .supportedFamilies([.systemMedium])
    }
}
