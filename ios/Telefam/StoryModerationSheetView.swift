import SwiftUI

/// Owner-only plain-language moderation modal showing why a story or video was
/// flagged/removed, optional category labels, Delete, and Appeal controls.
/// Never exposes internal risk scores or confidence levels.
struct StoryModerationSheetView: View {
    @Environment(\.colorScheme) private var scheme
    @Environment(\.dismiss) private var dismiss

    let group: StoryGroupDTO
    let onSubmitAppeal: (String, String) async -> Result<String, Error>
    let onDeleteStory: (String) async -> Void

    @State private var appealNote = ""
    @State private var submitting = false
    @State private var appealStatus: String?
    @State private var errorMessage: String?

    init(
        group: StoryGroupDTO,
        onSubmitAppeal: @escaping (String, String) async -> Result<String, Error>,
        onDeleteStory: @escaping (String) async -> Void
    ) {
        self.group = group
        self.onSubmitAppeal = onSubmitAppeal
        self.onDeleteStory = onDeleteStory
        _appealStatus = State(initialValue: group.appealStatus)
    }

    private var isRemoved: Bool { group.isRemovedByModeration }
    private var accent: Color { isRemoved ? .telefamRed : Color(red: 0.96, green: 0.62, blue: 0.04) }
    private var alreadyAppealed: Bool {
        guard let s = appealStatus else { return false }
        return !s.isEmpty
    }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    HStack(spacing: 12) {
                        ZStack {
                            Circle()
                                .fill(accent.opacity(0.16))
                                .frame(width: 44, height: 44)
                            Image(systemName: "exclamationmark.circle")
                                .font(.system(size: 22, weight: .semibold))
                                .foregroundColor(accent)
                        }
                        VStack(alignment: .leading, spacing: 2) {
                            Text(group.plainModerationTitle)
                                .font(.inter(18, weight: .bold))
                                .foregroundColor(.primary)
                            Text(group.plainModerationNotice)
                                .font(.inter(14, weight: .regular))
                                .foregroundColor(.secondary)
                        }
                    }

                    if let cats = group.moderationCategories, !cats.isEmpty {
                        ScrollView(.horizontal, showsIndicators: false) {
                            HStack(spacing: 6) {
                                ForEach(cats, id: \.self) { cat in
                                    Text(cat.replacingOccurrences(of: "/", with: " ")
                                        .replacingOccurrences(of: "-", with: " ")
                                        .replacingOccurrences(of: "_", with: " "))
                                        .font(.inter(12, weight: .medium))
                                        .foregroundColor(.primary.opacity(0.85))
                                        .padding(.horizontal, 10)
                                        .padding(.vertical, 5)
                                        .background(Color.primary.opacity(scheme == .dark ? 0.1 : 0.06))
                                        .clipShape(RoundedRectangle(cornerRadius: 8))
                                }
                            }
                        }
                    }

                    if alreadyAppealed {
                        HStack(spacing: 8) {
                            Image(systemName: "checkmark.circle.fill")
                                .foregroundColor(Color(red: 0.06, green: 0.73, blue: 0.51))
                            Text("Appeal submitted")
                                .font(.inter(13, weight: .semibold))
                                .foregroundColor(Color(red: 0.06, green: 0.73, blue: 0.51))
                        }
                        .padding(12)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .background(Color(red: 0.06, green: 0.73, blue: 0.51).opacity(0.14))
                        .clipShape(RoundedRectangle(cornerRadius: 14))
                    } else {
                        VStack(alignment: .leading, spacing: 6) {
                            TextField("Note (optional)", text: $appealNote, axis: .vertical)
                                .lineLimit(3...5)
                                .padding(12)
                                .background(scheme == .dark ? Color.white.opacity(0.06) : Color.black.opacity(0.04))
                                .clipShape(RoundedRectangle(cornerRadius: 14))
                                .onChange(of: appealNote) { val in
                                    if val.count > 500 { appealNote = String(val.prefix(500)) }
                                }
                            if let errorMessage {
                                Text(errorMessage)
                                    .font(.inter(12, weight: .medium))
                                    .foregroundColor(.telefamRed)
                            }
                        }
                    }

                    HStack(spacing: 10) {
                        Button(role: .destructive) {
                            Task {
                                await onDeleteStory(group.storyId)
                                dismiss()
                            }
                        } label: {
                            HStack(spacing: 6) {
                                Image(systemName: "trash")
                                Text("Delete").font(.inter(14, weight: .semibold))
                            }
                            .foregroundColor(.telefamRed)
                            .frame(maxWidth: .infinity, minHeight: 48)
                            .overlay(Capsule().stroke(Color.telefamRed.opacity(0.45), lineWidth: 1))
                        }

                        Button {
                            guard !submitting && !alreadyAppealed else { return }
                            submitting = true
                            errorMessage = nil
                            Task {
                                let res = await onSubmitAppeal(group.storyId, appealNote)
                                switch res {
                                case .success(let status):
                                    appealStatus = status
                                case .failure:
                                    errorMessage = "Appeal failed"
                                }
                                submitting = false
                            }
                        } label: {
                            Group {
                                if submitting {
                                    ProgressView().tint(.white)
                                } else {
                                    Text(alreadyAppealed ? "Appealed" : "Appeal")
                                        .font(.inter(14, weight: .bold))
                                        .foregroundColor(.white)
                                }
                            }
                            .frame(maxWidth: .infinity, minHeight: 48)
                            .background((submitting || alreadyAppealed) ? Color.telefamRed.opacity(0.5) : Color.telefamRed)
                            .clipShape(Capsule())
                        }
                        .disabled(submitting || alreadyAppealed)
                    }
                }
                .padding(20)
            }
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .navigationBarTrailing) {
                    Button("Done") { dismiss() }
                }
            }
        }
        .presentationDetents([.medium, .large])
    }
}
