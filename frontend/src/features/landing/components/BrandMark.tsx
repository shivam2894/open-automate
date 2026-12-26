interface BrandMarkProps {
  size?: 'sm' | 'md' | 'lg';
  className?: string;
}

export function BrandMark({ size = 'sm', className = '' }: BrandMarkProps) {
  const dimensions =
    size === 'lg'
      ? 'h-16 w-16 rounded-[18px] p-1.5'
      : size === 'md'
        ? 'h-11 w-11 rounded-[12px] p-1'
        : 'h-9 w-9 rounded-[10px] p-1';

  return (
    <span
      className={`relative inline-flex shrink-0 items-center justify-center bg-[#09181A] oa-logo-halo ${dimensions} ${className}`}
      aria-hidden="true"
    >
      <img
        src="/assets/aistudio/logo_9c17bbf2.png"
        alt=""
        className="h-full w-full object-contain select-none"
        draggable={false}
      />
    </span>
  );
}
