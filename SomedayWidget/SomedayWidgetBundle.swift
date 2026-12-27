import AppIntents
import SwiftUI
import WidgetKit

@main
struct SomedayWidgetBundle: WidgetBundle {
    var body: some Widget {
        UpNextWidget()
        RecordControl()
        OpenAndRecordControl()
        RecordingLiveActivity()
    }
}

struct RecordControl: ControlWidget {
    var body: some ControlWidgetConfiguration {
        StaticControlConfiguration(kind: "app.somedaybox.record") {
            ControlWidgetButton(action: RecordThoughtIntent()) {
                Label("Record a thought", systemImage: "mic.fill")
            }
        }
        .displayName("Record a thought")
        .description("Records without opening the app.")
    }
}

struct OpenAndRecordControl: ControlWidget {
    var body: some ControlWidgetConfiguration {
        StaticControlConfiguration(kind: "app.somedaybox.openrecord") {
            ControlWidgetButton(action: OpenAndRecordIntent()) {
                Label("Open and record", systemImage: "mic.badge.plus")
            }
        }
        .displayName("Open and record")
        .description("Opens the app, already recording.")
    }
}
