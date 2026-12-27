import ActivityKit
import SwiftUI
import WidgetKit

struct RecordingLiveActivity: Widget {
    var body: some WidgetConfiguration {
        ActivityConfiguration(for: RecordingAttributes.self) { context in
            RecordingCard(state: context.state)
                .padding(.horizontal, 16).padding(.vertical, 14)
                .activityBackgroundTint(RecordingCard.background)
                .activitySystemActionForegroundColor(.white)
        } dynamicIsland: { context in
            DynamicIsland {
                DynamicIslandExpandedRegion(.bottom) {
                    RecordingCard(state: context.state)
                }
            } compactLeading: {
                ThoughtBox(stage: context.state.stage).small(22)
            } compactTrailing: {
                if context.state.phase == .listening {
                    Text(context.attributes.startedAt, style: .timer)
                        .monospacedDigit().foregroundStyle(Color(hex: 0xE9B8FF))
                        .frame(maxWidth: 44)
                }
            } minimal: {
                ThoughtBox(stage: context.state.stage).small(20)
            }
        }
    }
}
