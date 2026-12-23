import { useEffect, useState } from 'react';
import { ChevronLeft, ChevronRight, Download, Image as ImageIcon, Trash2, X, ZoomIn, ZoomOut } from 'lucide-react';
import type { Attachment } from '../types/api';

interface AttachmentLightboxProps {
  images: Attachment[];
  activeIndex: number;
  coverAttachmentId: string | null;
  onClose: () => void;
  onChangeIndex: (nextIndex: number) => void;
  onSetCover?: (attachmentId: string | null) => void;
  onDelete?: (attachmentId: string) => void;
}

export function AttachmentLightbox({
  images,
  activeIndex,
  coverAttachmentId,
  onClose,
  onChangeIndex,
  onSetCover,
  onDelete,
}: AttachmentLightboxProps) {
  const [zoomed, setZoomed] = useState(false);
  const current = images[activeIndex];

  useEffect(() => {
    setZoomed(false);
  }, [activeIndex]);

  useEffect(() => {
    const handleKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') onClose();
      if (e.key === 'ArrowLeft' && activeIndex > 0) onChangeIndex(activeIndex - 1);
      if (e.key === 'ArrowRight' && activeIndex < images.length - 1) onChangeIndex(activeIndex + 1);
    };
    window.addEventListener('keydown', handleKey);
    return () => window.removeEventListener('keydown', handleKey);
  }, [activeIndex, images.length, onClose, onChangeIndex]);

  if (!current) return null;

  const isCover = coverAttachmentId === current.id;

  return (
    <div
      className="fixed inset-0 z-50 flex flex-col bg-black/85 backdrop-blur-xs"
      role="dialog"
      aria-modal="true"
      aria-label={`Visor de imagen: ${current.originalFilename}`}
    >
      <div className="flex items-center justify-between border-b border-white/10 px-4 py-3 text-white">
        <div className="min-w-0">
          <p className="truncate text-sm font-medium">{current.originalFilename}</p>
          <p className="text-[11px] text-white/60 tabular-nums">
            {activeIndex + 1} / {images.length} · Subido por {current.uploadedByName}
          </p>
        </div>
        <div className="flex items-center gap-2">
          <button
            type="button"
            onClick={() => setZoomed((z) => !z)}
            className="inline-flex h-8 w-8 items-center justify-center rounded-md bg-white/10 text-white hover:bg-white/20 transition-colors"
            title={zoomed ? 'Ajustar' : 'Zoom'}
          >
            {zoomed ? <ZoomOut className="h-4 w-4" /> : <ZoomIn className="h-4 w-4" />}
          </button>
          {onSetCover && (
            <button
              type="button"
              onClick={() => onSetCover(isCover ? null : current.id)}
              className={`inline-flex h-8 items-center gap-1.5 rounded-md px-2.5 text-xs font-medium transition-colors ${
                isCover
                  ? 'bg-accent text-white hover:bg-accent-hover'
                  : 'bg-white/10 text-white hover:bg-white/20'
              }`}
            >
              <ImageIcon className="h-3.5 w-3.5" />
              {isCover ? 'Quitar portada' : 'Usar como portada'}
            </button>
          )}
          <a
            href={current.downloadUrl}
            download={current.originalFilename}
            className="inline-flex h-8 w-8 items-center justify-center rounded-md bg-white/10 text-white hover:bg-white/20 transition-colors"
            title="Descargar"
          >
            <Download className="h-4 w-4" />
          </a>
          {onDelete && (
            <button
              type="button"
              onClick={() => onDelete(current.id)}
              className="inline-flex h-8 w-8 items-center justify-center rounded-md bg-red-500/20 text-red-200 hover:bg-red-500/40 transition-colors"
              title="Eliminar"
            >
              <Trash2 className="h-4 w-4" />
            </button>
          )}
          <button
            type="button"
            onClick={onClose}
            className="inline-flex h-8 w-8 items-center justify-center rounded-md bg-white/10 text-white hover:bg-white/20 transition-colors"
            title="Cerrar (Esc)"
          >
            <X className="h-4 w-4" />
          </button>
        </div>
      </div>

      <div
        className="relative flex flex-1 items-center justify-center overflow-auto p-6"
        onClick={(e) => {
          if (e.target === e.currentTarget) onClose();
        }}
      >
        {activeIndex > 0 && (
          <button
            type="button"
            onClick={() => onChangeIndex(activeIndex - 1)}
            className="fixed left-4 top-1/2 -translate-y-1/2 rounded-full bg-white/10 p-2 text-white hover:bg-white/25 transition-colors"
            aria-label="Imagen anterior"
          >
            <ChevronLeft className="h-6 w-6" />
          </button>
        )}

        <img
          src={current.downloadUrl}
          alt={current.originalFilename}
          onClick={() => setZoomed((z) => !z)}
          className={`rounded-md object-contain transition-transform duration-200 cursor-zoom-in ${
            zoomed ? 'max-h-none max-w-none scale-150 cursor-zoom-out' : 'max-h-full max-w-full'
          }`}
        />

        {activeIndex < images.length - 1 && (
          <button
            type="button"
            onClick={() => onChangeIndex(activeIndex + 1)}
            className="fixed right-4 top-1/2 -translate-y-1/2 rounded-full bg-white/10 p-2 text-white hover:bg-white/25 transition-colors"
            aria-label="Imagen siguiente"
          >
            <ChevronRight className="h-6 w-6" />
          </button>
        )}
      </div>
    </div>
  );
}
