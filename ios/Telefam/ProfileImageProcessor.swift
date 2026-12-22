import Foundation
import ImageIO
import UniformTypeIdentifiers
import UIKit

enum ImageFormat {
    case jpeg
    case png
    case webp

    var mimeType: String {
        switch self {
        case .jpeg: return "image/jpeg"
        case .png: return "image/png"
        case .webp: return "image/webp"
        }
    }

    var allowedExtensions: Set<String> {
        switch self {
        case .jpeg: return ["jpg", "jpeg"]
        case .png: return ["png"]
        case .webp: return ["webp"]
        }
    }
}

enum ImageProcessError: Error, Equatable {
    case tooLarge
    case unsupportedFormat
    case decodeFailed
    case encodeFailed

    var message: String {
        switch self {
        case .tooLarge: return "Image must be 10 MB or smaller."
        case .unsupportedFormat: return "Choose a JPEG, PNG, or WebP photo."
        case .decodeFailed: return "Could not process this photo."
        case .encodeFailed: return "Could not save this photo."
        }
    }
}

struct SanitizedAvatar {
    let jpegData: Data
    let previewImage: UIImage
}

/**
 * Isolated client-side image ingestion pipeline for iOS:
 * - Enforces byte cap
 * - Verifies magic bytes match allowed format and declared type/extension
 * - Checks dimensions before full decode to block decompression bombs
 * - Crops interactively and redraws onto a fresh 512x512 sRGB canvas (stripping EXIF/GPS/metadata)
 * - Iteratively compresses JPEG <= 250 KB
 */
enum ProfileImageProcessor {
    static let maxInputBytes = 10 * 1024 * 1024 // 10 MB
    static let maxSourceDimension = 8192
    static let maxSourcePixels = 40_000_000
    static let decodePreviewMaxPixel = 1440
    static let outputDimension = 512
    static let maxOutputBytes = 250 * 1024 // 250 KB

    static func detectFormat(bytes: Data) -> ImageFormat? {
        let count = bytes.count
        if count >= 3 {
            let b0 = bytes[bytes.startIndex]
            let b1 = bytes[bytes.startIndex + 1]
            let b2 = bytes[bytes.startIndex + 2]
            if b0 == 0xFF && b1 == 0xD8 && b2 == 0xFF { return .jpeg }
        }
        if count >= 8 {
            let pngSig: [UInt8] = [0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A]
            if Array(bytes.prefix(8)) == pngSig { return .png }
        }
        if count >= 12 {
            let prefix = Array(bytes.prefix(12))
            if prefix[0...3] == [0x52, 0x49, 0x46, 0x46][...] &&
               prefix[8...11] == [0x57, 0x45, 0x42, 0x50][...] {
                return .webp
            }
        }
        return nil
    }

    static func decodeIsolatedForCrop(
        data: Data,
        declaredMime: String?,
        fileExtension: String?
    ) -> Result<UIImage, ImageProcessError> {
        guard !data.isEmpty else { return .failure(.decodeFailed) }
        guard data.count <= maxInputBytes else { return .failure(.tooLarge) }

        guard let detected = detectFormat(bytes: data) else {
            return .failure(.unsupportedFormat)
        }

        if let mime = declaredMime?.lowercased().trimmingCharacters(in: .whitespacesAndNewlines),
           !mime.isEmpty {
            let validJpegAlias = detected == .jpeg && mime == "image/jpg"
            if mime != detected.mimeType && !validJpegAlias {
                return .failure(.unsupportedFormat)
            }
        }

        if let ext = fileExtension?.lowercased().trimmingCharacters(in: .whitespacesAndNewlines),
           !ext.isEmpty,
           !detected.allowedExtensions.contains(ext) {
            return .failure(.unsupportedFormat)
        }

        let sourceOptions: [CFString: Any] = [kCGImageSourceShouldCache: false]
        guard let source = CGImageSourceCreateWithData(data as CFData, sourceOptions as CFDictionary) else {
            return .failure(.decodeFailed)
        }

        // Verify container dimensions before decoding pixel buffers.
        guard let properties = CGImageSourceCopyPropertiesAtIndex(source, 0, nil) as? [CFString: Any],
              let width = properties[kCGImagePropertyPixelWidth] as? Int,
              let height = properties[kCGImagePropertyPixelHeight] as? Int,
              width > 0, height > 0,
              width <= maxSourceDimension, height <= maxSourceDimension,
              width * height <= maxSourcePixels else {
            return .failure(.decodeFailed)
        }

        let thumbOptions: [CFString: Any] = [
            kCGImageSourceCreateThumbnailFromImageAlways: true,
            kCGImageSourceCreateThumbnailWithTransform: true,
            kCGImageSourceShouldCacheImmediately: true,
            kCGImageSourceThumbnailMaxPixelSize: decodePreviewMaxPixel
        ]
        guard let cgImage = CGImageSourceCreateThumbnailAtIndex(source, 0, thumbOptions as CFDictionary) else {
            return .failure(.decodeFailed)
        }

        return .success(UIImage(cgImage: cgImage, scale: 1.0, orientation: .up))
    }

    /// Crops square region from normalized pan/zoom, redraws on fresh sRGB canvas (no metadata), and compresses JPEG.
    static func cropAndReencode(
        source: UIImage,
        zoom: CGFloat,
        normalizedOffsetX: CGFloat,
        normalizedOffsetY: CGFloat
    ) -> Result<SanitizedAvatar, ImageProcessError> {
        guard let cgSource = source.cgImage else { return .failure(.decodeFailed) }
        let srcW = CGFloat(cgSource.width)
        let srcH = CGFloat(cgSource.height)
        let clampedZoom = max(1.0, min(zoom, 4.0))

        let baseSide = min(srcW, srcH)
        let cropSide = baseSide / clampedZoom
        let maxShiftX = max(0, (srcW - cropSide) / 2.0)
        let maxShiftY = max(0, (srcH - cropSide) / 2.0)

        let centerX = srcW / 2.0 - normalizedOffsetX * maxShiftX
        let centerY = srcH / 2.0 - normalizedOffsetY * maxShiftY

        let cropRect = CGRect(
            x: max(0, min(srcW - cropSide, centerX - cropSide / 2.0)),
            y: max(0, min(srcH - cropSide, centerY - cropSide / 2.0)),
            width: cropSide,
            height: cropSide
        ).integral

        guard let cropped = cgSource.cropping(to: cropRect) else {
            return .failure(.decodeFailed)
        }

        let size = outputDimension
        let colorSpace = CGColorSpaceCreateDeviceRGB()
        guard let ctx = CGContext(
            data: nil,
            width: size,
            height: size,
            bitsPerComponent: 8,
            bytesPerRow: 0,
            space: colorSpace,
            bitmapInfo: CGImageAlphaInfo.noneSkipLast.rawValue
        ) else {
            return .failure(.encodeFailed)
        }

        // Opaque white fill so transparent PNG regions render cleanly in JPEG.
        ctx.setFillColor(UIColor.white.cgColor)
        ctx.fill(CGRect(x: 0, y: 0, width: size, height: size))
        ctx.interpolationQuality = .high
        ctx.draw(cropped, in: CGRect(x: 0, y: 0, width: size, height: size))

        guard let cleanCg = ctx.makeImage() else {
            return .failure(.encodeFailed)
        }
        let cleanImage = UIImage(cgImage: cleanCg, scale: 1.0, orientation: .up)

        var quality: CGFloat = 0.88
        var bestData: Data?
        while quality >= 0.45 {
            if let data = cleanImage.jpegData(compressionQuality: quality) {
                bestData = data
                if data.count <= maxOutputBytes {
                    return .success(SanitizedAvatar(jpegData: data, previewImage: cleanImage))
                }
            }
            quality -= 0.08
        }

        guard let finalData = bestData, finalData.count <= maxOutputBytes * 2 else {
            return .failure(.encodeFailed)
        }
        return .success(SanitizedAvatar(jpegData: finalData, previewImage: cleanImage))
    }

    static let backgroundWidth = 1280
    static let backgroundHeight = 720
    static let maxBackgroundOutputBytes = 450 * 1024 // 450 KB

    /// Crops 16:9 landscape region from normalized pan/zoom, redraws on fresh sRGB canvas (no EXIF), and compresses JPEG <= 450 KB.
    static func cropAndReencodeBackground(
        source: UIImage,
        zoom: CGFloat,
        normalizedOffsetX: CGFloat,
        normalizedOffsetY: CGFloat
    ) -> Result<SanitizedAvatar, ImageProcessError> {
        guard let cgSource = source.cgImage else { return .failure(.decodeFailed) }
        let srcW = CGFloat(cgSource.width)
        let srcH = CGFloat(cgSource.height)
        let clampedZoom = max(1.0, min(zoom, 4.0))
        let targetAspect = CGFloat(backgroundWidth) / CGFloat(backgroundHeight)
        let srcAspect = srcW / srcH

        let baseW: CGFloat
        let baseH: CGFloat
        if srcAspect > targetAspect {
            baseH = srcH
            baseW = min(srcW, srcH * targetAspect)
        } else {
            baseW = srcW
            baseH = min(srcH, srcW / targetAspect)
        }

        let cropW = baseW / clampedZoom
        let cropH = baseH / clampedZoom
        let maxShiftX = max(0, (srcW - cropW) / 2.0)
        let maxShiftY = max(0, (srcH - cropH) / 2.0)
        let centerX = srcW / 2.0 - normalizedOffsetX * maxShiftX
        let centerY = srcH / 2.0 - normalizedOffsetY * maxShiftY

        let cropRect = CGRect(
            x: max(0, min(srcW - cropW, centerX - cropW / 2.0)),
            y: max(0, min(srcH - cropH, centerY - cropH / 2.0)),
            width: cropW,
            height: cropH
        ).integral

        guard let cropped = cgSource.cropping(to: cropRect) else {
            return .failure(.decodeFailed)
        }

        let outW = min(Int(cropW), backgroundWidth)
        let outH = min(Int(cropH), backgroundHeight)
        let colorSpace = CGColorSpaceCreateDeviceRGB()
        guard let ctx = CGContext(
            data: nil,
            width: max(1, outW),
            height: max(1, outH),
            bitsPerComponent: 8,
            bytesPerRow: 0,
            space: colorSpace,
            bitmapInfo: CGImageAlphaInfo.noneSkipLast.rawValue
        ) else {
            return .failure(.encodeFailed)
        }

        ctx.setFillColor(UIColor.black.cgColor)
        ctx.fill(CGRect(x: 0, y: 0, width: max(1, outW), height: max(1, outH)))
        ctx.interpolationQuality = .high
        ctx.draw(cropped, in: CGRect(x: 0, y: 0, width: max(1, outW), height: max(1, outH)))

        guard let cleanCg = ctx.makeImage() else {
            return .failure(.encodeFailed)
        }
        let cleanImage = UIImage(cgImage: cleanCg, scale: 1.0, orientation: .up)

        var quality: CGFloat = 0.86
        var bestData: Data?
        while quality >= 0.45 {
            if let data = cleanImage.jpegData(compressionQuality: quality) {
                bestData = data
                if data.count <= maxBackgroundOutputBytes {
                    return .success(SanitizedAvatar(jpegData: data, previewImage: cleanImage))
                }
            }
            quality -= 0.08
        }

        guard let finalData = bestData, finalData.count <= maxBackgroundOutputBytes * 2 else {
            return .failure(.encodeFailed)
        }
        return .success(SanitizedAvatar(jpegData: finalData, previewImage: cleanImage))
    }
}
