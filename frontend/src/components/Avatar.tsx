import { useEffect, useState } from 'react';

export interface AvatarProps {
  name: string | null | undefined;
  src?: string | null;
  size?: 'xs' | 'sm' | 'md' | 'lg';
  className?: string;
}

const SIZE_CLASSES: Record<NonNullable<AvatarProps['size']>, string> = {
  xs: 'h-5 w-5 text-[10px]',
  sm: 'h-6 w-6 text-[10px]',
  md: 'h-7 w-7 text-[11px]',
  lg: 'h-12 w-12 text-sm',
};

function getInitials(name: string | null | undefined): string {
  if (!name || !name.trim()) return '?';
  const parts = name.trim().split(/\s+/);
  if (parts.length >= 2) {
    return (parts[0][0] + parts[1][0]).toUpperCase();
  }
  return parts[0].slice(0, 2).toUpperCase();
}

export function Avatar({ name, src, size = 'sm', className = '' }: AvatarProps) {
  const [failed, setFailed] = useState(false);

  useEffect(() => {
    setFailed(false);
  }, [src]);

  const showImage = Boolean(src) && !failed;
  const sizeClass = SIZE_CLASSES[size];

  if (showImage) {
    return (
      <img
        src={src as string}
        alt={name ?? 'Avatar'}
        title={name ?? undefined}
        onError={() => setFailed(true)}
        className={`${sizeClass} shrink-0 rounded-full object-cover border border-border-subtle ${className}`}
      />
    );
  }

  return (
    <span
      title={name ?? 'Sin asignar'}
      className={`inline-flex ${sizeClass} shrink-0 items-center justify-center rounded-full bg-accent/15 font-semibold text-accent ${className}`}
    >
      {getInitials(name)}
    </span>
  );
}
