import ActivityKit
import SwiftUI
import WidgetKit

@main
struct TransferActivityWidget: Widget {
    var body: some WidgetConfiguration {
        ActivityConfiguration(for: TransferActivityAttributes.self) { context in
            VStack(alignment: .leading, spacing: 8) {
                Label(context.isStale ? "Open Sendrift to check transfer" : context.state.title,
                      systemImage: "arrow.up.arrow.down")
                    .font(.headline)
                if let progress = context.state.progress, !context.isStale {
                    ProgressView(value: Double(progress), total: 100)
                        .accessibilityLabel("Transfer progress")
                }
            }
            .padding()
        } dynamicIsland: { context in
            DynamicIsland {
                DynamicIslandExpandedRegion(.center) {
                    Text(context.isStale ? "Open Sendrift to check transfer" : context.state.title)
                }
                DynamicIslandExpandedRegion(.bottom) {
                    if let progress = context.state.progress, !context.isStale {
                        ProgressView(value: Double(progress), total: 100)
                            .accessibilityLabel("Transfer progress")
                    }
                }
            } compactLeading: {
                Image(systemName: "arrow.up.arrow.down")
            } compactTrailing: {
                if let progress = context.state.progress, !context.isStale {
                    Text("\(progress)%").monospacedDigit()
                } else {
                    Image(systemName: "clock")
                }
            } minimal: {
                Image(systemName: "arrow.up.arrow.down")
            }
        }
    }
}
