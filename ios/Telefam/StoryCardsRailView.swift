import SwiftUI

struct StoryCardsRailView: View {
    @Environment(\.colorScheme) private var scheme
    @ObservedObject var store: StoriesStore
    let ownerAvatar: UIImage?
    let onCreateStory: () -> Void
    let onOpenStory: (StoryGroupDTO) -> Void
    var onOpenModerationModal: (StoryGroupDTO) -> Void = { _ in }

    var body: some View {
        let ranked = store.rankedHomeStories
        let ownerStory = ranked.first(where: { $0.isOwner })
        let others = ranked.filter { !$0.isOwner }

        ScrollView(.horizontal, showsIndicators: false) {
            LazyHStack(spacing: 10) {
                ownerCard(ownerStory: ownerStory)
                ForEach(others) { group in
                    otherCard(group: group)
                }
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 12)
        }
    }

    @ViewBuilder
    private func ownerCard(ownerStory: StoryGroupDTO?) -> some View {
        let cardBg = scheme == .dark ? Color(red: 0.08, green: 0.08, blue: 0.10) : Color(red: 0.95, green: 0.96, blue: 0.97)
        let isFailed: Bool = {
            if case .failed = store.uploadState { return true }
            return false
        }()

        ZStack {
            RoundedRectangle(cornerRadius: 18)
                .fill(cardBg)

            if case .failed(_, let cover) = store.uploadState, let cover {
                Image(uiImage: cover).resizable().scaledToFill()
            } else if let preview = ownerStory?.previewItem {
                storyPreviewContent(item: preview)
            } else if let ownerAvatar {
                Image(uiImage: ownerAvatar).resizable().scaledToFill()
            }

            LinearGradient(
                colors: [.black.opacity(0.18), .clear, .black.opacity(isFailed ? 0.72 : 0.62)],
                startPoint: .top,
                endPoint: .bottom
            )

            // Quiet retry affordance ONLY on permanent upload failure (zero spinners on Home!)
            if isFailed {
                ZStack {
                    Circle().fill(Color.red.opacity(0.88)).frame(width: 44, height: 44)
                    Image(systemName: "arrow.clockwise")
                        .font(.system(size: 17, weight: .bold))
                        .foregroundColor(.white)
                }
            }

            if let ownerStory, ownerStory.hasModerationWarning {
                let badgeColor: Color = ownerStory.isRemovedByModeration ? .telefamRed : Color(red: 0.96, green: 0.62, blue: 0.04)
                VStack {
                    HStack {
                        Button {
                            onOpenModerationModal(ownerStory)
                        } label: {
                            HStack(spacing: 4) {
                                Image(systemName: "exclamationmark.circle.fill")
                                    .font(.system(size: 10, weight: .bold))
                                Text(ownerStory.isRemovedByModeration ? "Removed" : "Warning")
                                    .font(.inter(9, weight: .bold))
                            }
                            .foregroundColor(.white)
                            .padding(.horizontal, 6)
                            .padding(.vertical, 3)
                            .background(badgeColor)
                            .clipShape(Capsule())
                        }
                        .padding(7)
                        Spacer()
                    }
                    Spacer()
                }
            }

            if ownerStory != nil {
                VStack {
                    HStack {
                        Spacer()
                        Button(action: onCreateStory) {
                            Image(systemName: "plus")
                                .font(.system(size: 13, weight: .bold))
                                .foregroundColor(.white)
                                .frame(width: 28, height: 28)
                                .background(Color.telefamRed)
                                .clipShape(Circle())
                                .overlay(Circle().stroke(Color.white, lineWidth: 2))
                                .padding(8)
                        }
                        .accessibilityLabel("Add story")
                    }
                    Spacer()
                }
            }

            VStack(spacing: 6) {
                Spacer()
                if ownerStory == nil && !isFailed {
                    ZStack {
                        Circle()
                            .fill(LinearGradient(colors: [.telefamRedBright, .telefamRed, .telefamRedDeep], startPoint: .top, endPoint: .bottom))
                            .frame(width: 34, height: 34)
                            .overlay(Circle().stroke(Color.white, lineWidth: 2))
                        Image(systemName: "plus")
                            .font(.system(size: 16, weight: .bold))
                            .foregroundColor(.white)
                    }
                }
                Text(labelText(ownerStory: ownerStory, isFailed: isFailed))
                    .font(.inter(12, weight: .semibold))
                    .foregroundColor(.white)
                    .lineLimit(1)
            }
            .padding(.bottom, 8)
            .padding(.horizontal, 8)
        }
        .frame(width: 108, height: 164)
        .clipShape(RoundedRectangle(cornerRadius: 18))
        .overlay(
            RoundedRectangle(cornerRadius: 18)
                .stroke(
                    (ownerStory?.isRemovedByModeration == true || isFailed) ? Color.telefamRed
                    : ownerStory?.isFlagged == true ? Color(red: 0.96, green: 0.62, blue: 0.04)
                    : ownerStory != nil ? Color.telefamRed
                    : Color.primary.opacity(0.1),
                    lineWidth: (ownerStory != nil || isFailed) ? 2 : 1
                )
        )
        .onTapGesture {
            if let ownerStory {
                onOpenStory(ownerStory)
            } else {
                onCreateStory()
            }
        }
    }

    private func labelText(ownerStory: StoryGroupDTO?, isFailed: Bool) -> String {
        if isFailed { return "Retry" }
        return ownerStory != nil ? "Your story" : "Create"
    }

    @ViewBuilder
    private func otherCard(group: StoryGroupDTO) -> some View {
        ZStack {
            RoundedRectangle(cornerRadius: 18)
                .fill(scheme == .dark ? Color(red: 0.08, green: 0.08, blue: 0.10) : Color.gray.opacity(0.2))

            if let preview = group.previewItem {
                storyPreviewContent(item: preview)
            }

            LinearGradient(
                colors: [.black.opacity(0.28), .clear, .black.opacity(0.72)],
                startPoint: .top,
                endPoint: .bottom
            )

            VStack {
                HStack {
                    ZStack(alignment: .bottomTrailing) {
                        AsyncImage(url: group.ownerAvatarUrl.flatMap(URL.init(string:))) { phase in
                            if let img = phase.image {
                                img.resizable().scaledToFill()
                            } else {
                                Color.gray.opacity(0.4)
                            }
                        }
                        .frame(width: 30, height: 30)
                        .clipShape(Circle())
                        .overlay(Circle().stroke(group.hasUnseen ? Color.telefamRedBright : Color.white.opacity(0.5), lineWidth: 2))

                        if group.ownerOnline {
                            Circle()
                                .fill(Color.green)
                                .frame(width: 9, height: 9)
                                .overlay(Circle().stroke(Color.black, lineWidth: 1.5))
                        }
                    }
                    Spacer()
                    if group.aiLabeled {
                        Text("AI")
                            .font(.inter(9, weight: .bold))
                            .foregroundColor(.white)
                            .padding(.horizontal, 5)
                            .padding(.vertical, 2)
                            .background(Color.black.opacity(0.62))
                            .clipShape(RoundedRectangle(cornerRadius: 6))
                    }
                }
                .padding(8)
                Spacer()
                HStack {
                    Text(group.ownerDisplayName.isEmpty ? group.ownerUsername : group.ownerDisplayName)
                        .font(.inter(12, weight: .semibold))
                        .foregroundColor(.white)
                        .lineLimit(1)
                    Spacer()
                }
                .padding(.horizontal, 9)
                .padding(.bottom, 8)
            }
        }
        .frame(width: 108, height: 164)
        .clipShape(RoundedRectangle(cornerRadius: 18))
        .overlay(
            RoundedRectangle(cornerRadius: 18)
                .stroke(
                    LinearGradient(colors: [.telefamRedBright, .telefamRed], startPoint: .topLeading, endPoint: .bottomTrailing),
                    lineWidth: group.hasUnseen ? 2 : 1
                )
        )
        .onTapGesture { onOpenStory(group) }
    }

    @ViewBuilder
    private func storyPreviewContent(item: StoryItemDTO) -> some View {
        if item.mediaKind == "TEXT" {
            let bg = StoryCatalog.background(for: item.textBgId)
            ZStack {
                LinearGradient(colors: [bg.start, bg.end], startPoint: .topLeading, endPoint: .bottomTrailing)
                Text(item.textBody ?? "")
                    .font(.system(size: 12, weight: .bold, design: StoryCatalog.fontDesign(for: item.textFontId)))
                    .foregroundColor(StoryCatalog.color(fromHex: item.textColorHex))
                    .multilineTextAlignment(.center)
                    .lineLimit(4)
                    .padding(.horizontal, 8)
            }
        } else if item.mediaKind == "VIDEO" {
            if let thumb = item.thumbnailUrl.flatMap(URL.init(string:)) {
                AsyncImage(url: thumb) { phase in
                    if let img = phase.image {
                        img.resizable().scaledToFill()
                    } else {
                        videoPlaceholderGradient
                    }
                }
            } else {
                videoPlaceholderGradient
            }
        } else {
            AsyncImage(url: (item.thumbnailUrl ?? item.mediaUrl).flatMap(URL.init(string:))) { phase in
                if let img = phase.image {
                    img.resizable().scaledToFill()
                } else {
                    Color.black.opacity(0.35)
                }
            }
        }
    }

    private var videoPlaceholderGradient: some View {
        ZStack {
            LinearGradient(
                colors: [Color(red: 0.16, green: 0.16, blue: 0.22), Color(red: 0.09, green: 0.09, blue: 0.13)],
                startPoint: .topLeading,
                endPoint: .bottomTrailing
            )
            Image(systemName: "video.fill")
                .font(.system(size: 20, weight: .medium))
                .foregroundColor(.white.opacity(0.55))
        }
    }
}
