package com.agileorganizer.media;

import com.agileorganizer.exception.BusinessException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.core.io.UrlResource;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.*;

@Service
public class StorageService {

    public static final long MAX_GENERAL_BYTES = 10L * 1024 * 1024;   // 10 MB
    public static final long MAX_AV_BYTES = 25L * 1024 * 1024;        // 25 MB
    public static final long MAX_BRANDING_BYTES = 5L * 1024 * 1024;   // 5 MB

    public static final Set<String> ALLOWED_IMAGE_MIMES = Set.of(
            "image/png", "image/jpeg", "image/webp", "image/gif"
    );

    public static final Set<String> ALLOWED_ATTACHMENT_MIMES = Set.of(
            "image/png", "image/jpeg", "image/webp", "image/gif",
            "application/pdf", "text/plain", "application/zip", "application/x-zip-compressed",
            "audio/webm", "audio/mp4", "audio/mpeg", "audio/ogg",
            "video/webm", "video/mp4"
    );

    private static final Map<String, String> EXT_BY_MIME = Map.ofEntries(
            Map.entry("image/png", ".png"),
            Map.entry("image/jpeg", ".jpg"),
            Map.entry("image/webp", ".webp"),
            Map.entry("image/gif", ".gif"),
            Map.entry("application/pdf", ".pdf"),
            Map.entry("text/plain", ".txt"),
            Map.entry("application/zip", ".zip"),
            Map.entry("application/x-zip-compressed", ".zip"),
            Map.entry("audio/webm", ".weba"),
            Map.entry("audio/mp4", ".m4a"),
            Map.entry("audio/mpeg", ".mp3"),
            Map.entry("audio/ogg", ".ogg"),
            Map.entry("video/webm", ".webm"),
            Map.entry("video/mp4", ".mp4")
    );

    private final Path rootDir;
    private final Path brandingDir;

    public StorageService(@Value("${app.storage.dir:uploads}") String storageDir) {
        this.rootDir = Paths.get(storageDir).toAbsolutePath().normalize();
        this.brandingDir = this.rootDir.resolve("branding").normalize();
        try {
            Files.createDirectories(this.rootDir);
            Files.createDirectories(this.brandingDir);
        } catch (IOException ex) {
            throw new IllegalStateException("No se pudo inicializar el directorio de almacenamiento: " + this.rootDir, ex);
        }
    }

    public StoredFile storeAttachment(MultipartFile file) {
        return store(file, ALLOWED_ATTACHMENT_MIMES, false, rootDir);
    }

    public StoredFile storeImage(MultipartFile file) {
        return store(file, ALLOWED_IMAGE_MIMES, true, brandingDir);
    }

    private StoredFile store(MultipartFile file, Set<String> allowedMimes, boolean brandingLimit, Path targetDir) {
        if (file == null || file.isEmpty()) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "EMPTY_FILE",
                    "El archivo está vacío.",
                    "Selecciona un archivo válido para subir."
            );
        }

        String rawMime = normalizeMime(file.getContentType());
        String origName = sanitizeFilename(file.getOriginalFilename());
        String lowerName = origName.toLowerCase(Locale.ROOT);

        // Explicitly block SVG and HTML
        if (rawMime.contains("svg") || rawMime.contains("html")
                || lowerName.endsWith(".svg") || lowerName.endsWith(".svgz")
                || lowerName.endsWith(".html") || lowerName.endsWith(".htm")) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "UNSUPPORTED_MEDIA_TYPE",
                    "Los archivos SVG y HTML no están permitidos por seguridad.",
                    "Sube una imagen PNG, JPEG, WebP, GIF, PDF o archivo multimedia."
            );
        }

        if (!allowedMimes.contains(rawMime)) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "UNSUPPORTED_MEDIA_TYPE",
                    "Tipo de archivo no permitido: " + rawMime,
                    "Formatos permitidos: PNG, JPEG, WebP, GIF" + (brandingLimit ? "." : ", PDF, TXT, ZIP, WebM, MP4, MP3, OGG.")
            );
        }

        long maxBytes = brandingLimit
                ? MAX_BRANDING_BYTES
                : (isAudioOrVideo(rawMime) ? MAX_AV_BYTES : MAX_GENERAL_BYTES);

        if (file.getSize() > maxBytes) {
            long maxMb = maxBytes / (1024 * 1024);
            throw new BusinessException(
                    HttpStatus.PAYLOAD_TOO_LARGE,
                    "FILE_TOO_LARGE",
                    "El archivo supera el límite permitido de " + maxMb + " MB.",
                    "Reduce el tamaño del archivo e inténtalo de nuevo."
            );
        }

        validateMagicBytes(file, rawMime);

        String ext = EXT_BY_MIME.getOrDefault(rawMime, "");
        String storageKey = UUID.randomUUID() + ext;
        Path target = resolveSafePath(targetDir, storageKey);

        try (InputStream in = file.getInputStream()) {
            Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException ex) {
            throw new BusinessException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "STORAGE_ERROR",
                    "No se pudo guardar el archivo en el servidor.",
                    "Inténtalo de nuevo en unos momentos."
            );
        }

        return new StoredFile(storageKey, origName, rawMime, file.getSize());
    }

    public Resource loadAsResource(String storageKey) {
        return loadAsResource(rootDir, storageKey);
    }

    public Resource loadBrandingAsResource(String storageKey) {
        return loadAsResource(brandingDir, storageKey);
    }

    private Resource loadAsResource(Path baseDir, String storageKey) {
        Path path = resolveSafePath(baseDir, storageKey);
        if (!Files.exists(path) || !Files.isReadable(path)) {
            throw new BusinessException(
                    HttpStatus.NOT_FOUND,
                    "RESOURCE_NOT_FOUND",
                    "Archivo no encontrado.",
                    "Puede que el archivo haya sido eliminado."
            );
        }
        try {
            return new UrlResource(path.toUri());
        } catch (IOException ex) {
            throw new BusinessException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "STORAGE_ERROR",
                    "Error al leer el archivo.",
                    "Inténtalo de nuevo en unos momentos."
            );
        }
    }

    public void deleteQuietly(String storageKey) {
        deleteQuietly(rootDir, storageKey);
    }

    public void deleteBrandingQuietly(String storageKey) {
        deleteQuietly(brandingDir, storageKey);
    }

    private void deleteQuietly(Path baseDir, String storageKey) {
        if (storageKey == null || storageKey.isBlank()) {
            return;
        }
        try {
            Path path = resolveSafePath(baseDir, storageKey);
            Files.deleteIfExists(path);
        } catch (Exception ignored) {
        }
    }

    public String detectContentType(String storageKey) {
        String lower = storageKey.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".png")) return "image/png";
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) return "image/jpeg";
        if (lower.endsWith(".webp")) return "image/webp";
        if (lower.endsWith(".gif")) return "image/gif";
        if (lower.endsWith(".pdf")) return "application/pdf";
        if (lower.endsWith(".txt")) return "text/plain";
        if (lower.endsWith(".zip")) return "application/zip";
        if (lower.endsWith(".weba")) return "audio/webm";
        if (lower.endsWith(".m4a")) return "audio/mp4";
        if (lower.endsWith(".mp3")) return "audio/mpeg";
        if (lower.endsWith(".ogg")) return "audio/ogg";
        if (lower.endsWith(".webm")) return "video/webm";
        if (lower.endsWith(".mp4")) return "video/mp4";
        return "application/octet-stream";
    }

    public boolean isInlineSafe(String mimeType) {
        if (mimeType == null) return false;
        return ALLOWED_IMAGE_MIMES.contains(mimeType)
                || mimeType.startsWith("audio/")
                || mimeType.startsWith("video/");
    }

    public String extractKeyFromUrl(String url) {
        if (url == null || !url.startsWith("/api/media/files/")) {
            return null;
        }
        return url.substring("/api/media/files/".length());
    }

    private Path resolveSafePath(Path baseDir, String storageKey) {
        if (storageKey == null || storageKey.isBlank()
                || storageKey.contains("..") || storageKey.contains("/") || storageKey.contains("\\")) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_STORAGE_KEY",
                    "Identificador de archivo inválido.",
                    "Verifica la URL del archivo."
            );
        }
        Path resolved = baseDir.resolve(storageKey).normalize();
        if (!resolved.startsWith(baseDir)) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_STORAGE_KEY",
                    "Ruta de archivo no permitida.",
                    "Verifica la URL del archivo."
            );
        }
        return resolved;
    }

    private String normalizeMime(String raw) {
        if (raw == null || raw.isBlank()) {
            return "application/octet-stream";
        }
        int semi = raw.indexOf(';');
        return (semi >= 0 ? raw.substring(0, semi) : raw).trim().toLowerCase(Locale.ROOT);
    }

    private String sanitizeFilename(String original) {
        if (original == null || original.isBlank()) {
            return "archivo";
        }
        String base = Paths.get(original).getFileName().toString()
                .replaceAll("[\\r\\n\"\\\\/]+", "_")
                .trim();
        if (base.isEmpty()) {
            return "archivo";
        }
        return base.length() > 200 ? base.substring(base.length() - 200) : base;
    }

    private boolean isAudioOrVideo(String mime) {
        return mime.startsWith("audio/") || mime.startsWith("video/");
    }

    private void validateMagicBytes(MultipartFile file, String mime) {
        byte[] header = new byte[12];
        int read;
        try (InputStream in = file.getInputStream()) {
            read = in.read(header);
        } catch (IOException ex) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_FILE",
                    "No se pudo leer el contenido del archivo.",
                    "Intenta subir el archivo de nuevo."
            );
        }
        if (read < 4) {
            if (ALLOWED_IMAGE_MIMES.contains(mime) || "application/pdf".equals(mime) || mime.contains("zip")) {
                throw invalidMagic(mime);
            }
            return;
        }

        boolean valid = switch (mime) {
            case "image/png" -> read >= 8
                    && (header[0] & 0xFF) == 0x89 && header[1] == 'P' && header[2] == 'N' && header[3] == 'G';
            case "image/jpeg" -> (header[0] & 0xFF) == 0xFF && (header[1] & 0xFF) == 0xD8 && (header[2] & 0xFF) == 0xFF;
            case "image/gif" -> header[0] == 'G' && header[1] == 'I' && header[2] == 'F' && header[3] == '8';
            case "image/webp" -> read >= 12
                    && header[0] == 'R' && header[1] == 'I' && header[2] == 'F' && header[3] == 'F'
                    && header[8] == 'W' && header[9] == 'E' && header[10] == 'B' && header[11] == 'P';
            case "application/pdf" -> header[0] == '%' && header[1] == 'P' && header[2] == 'D' && header[3] == 'F';
            case "application/zip", "application/x-zip-compressed" -> header[0] == 'P' && header[1] == 'K';
            default -> true;
        };

        if (!valid) {
            throw invalidMagic(mime);
        }
    }

    private BusinessException invalidMagic(String mime) {
        return new BusinessException(
                HttpStatus.BAD_REQUEST,
                "INVALID_FILE_SIGNATURE",
                "El contenido del archivo no coincide con el tipo declarado (" + mime + ").",
                "Verifica que el archivo no esté corrupto y vuelve a subirlo."
        );
    }

    public record StoredFile(String storageKey, String originalFilename, String mimeType, long sizeBytes) {
    }
}
