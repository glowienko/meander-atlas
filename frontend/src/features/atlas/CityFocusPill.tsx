import { Building2, Globe2, X } from "lucide-react";
import { CountryFlag } from "./CountryFlag";

export interface FocusedCity {
  id: string;
  name: string;
  countryCode: string;
  lat: number;
  lng: number;
}

interface CityFocusPillProps {
  city: FocusedCity;
  visiblePinCount: number;
  offsetForStats?: boolean;
  onOpenCountry: (countryCode: string) => void;
  onClose: () => void;
}

export function CityFocusPill({
  city,
  visiblePinCount,
  offsetForStats = false,
  onOpenCountry,
  onClose,
}: CityFocusPillProps) {
  return (
    <aside
      data-testid="city-focus-pill"
      aria-label={`Focused city: ${city.name}`}
      className={`atlas-panel pointer-events-auto fixed bottom-4 left-4 z-20 flex max-w-[calc(100vw-2rem)] items-center gap-3 px-3.5 py-2.5 text-[13px] transition-[left] motion-reduce:transition-none ${
        offsetForStats ? "md:left-(--atlas-stats-offset)" : ""
      }`}
    >
      <div className="flex min-w-0 items-center gap-2">
        {city.countryCode ? (
          <CountryFlag code={city.countryCode} decorative className="text-[17px]" />
        ) : (
          <Building2 className="h-4 w-4 shrink-0 text-atlas-accent" aria-hidden="true" />
        )}
        <div className="min-w-0">
          <div className="flex items-center gap-1.5">
            <span className="font-editorial truncate text-[15px] font-semibold text-atlas-ink">
              {city.name}
            </span>
            {city.countryCode && (
              <span className="text-[11px] font-medium text-atlas-muted">{city.countryCode}</span>
            )}
          </div>
          <p className="text-[11.5px] text-atlas-muted tabular-nums">
            City focus · {visiblePinCount} saved {visiblePinCount === 1 ? "pin" : "pins"} in view
          </p>
        </div>
      </div>

      {city.countryCode && (
        <button
          type="button"
          data-testid="city-open-country-button"
          onClick={() => onOpenCountry(city.countryCode)}
          className="atlas-pill shrink-0 gap-1 px-2.5 py-1 text-[12px]"
        >
          <Globe2 className="h-3.5 w-3.5" aria-hidden="true" />
          Country
        </button>
      )}

      <button
        type="button"
        aria-label="Clear city focus"
        onClick={onClose}
        className="atlas-icon-button shrink-0"
      >
        <X className="h-4 w-4" aria-hidden="true" />
      </button>
    </aside>
  );
}
