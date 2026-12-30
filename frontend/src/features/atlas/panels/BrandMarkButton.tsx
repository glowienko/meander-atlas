import { publicAssetUrl } from "../../../demo/demoMode";

interface BrandMarkButtonProps {
  onResetView: () => void;
}

export function BrandMarkButton({ onResetView }: BrandMarkButtonProps) {
  return (
    <button
      type="button"
      data-testid="brand-logo-button"
      aria-label="MeanderAtlas — Reset to world view"
      title="Reset to world view"
      onClick={onResetView}
      className="pointer-events-auto fixed top-3 left-4 z-20 hidden h-11 w-11 cursor-pointer items-center justify-center rounded-full bg-transparent p-1 transition-transform hover:scale-105 motion-reduce:transform-none focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-atlas-accent sm:inline-flex"
    >
      <img
        src={publicAssetUrl("logo-mark.png")}
        alt="MeanderAtlas"
        width={36}
        height={36}
        className="h-9 w-9 select-none object-contain"
      />
    </button>
  );
}
