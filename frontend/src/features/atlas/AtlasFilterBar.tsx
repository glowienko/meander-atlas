import { Search, X } from "lucide-react";
import type {
  AccountListFacetView,
  CategoryStatView,
  ListPreferenceRequest,
  PlaceCategory,
} from "../../api/client";
import { CATEGORY_OPTIONS, DERIVED_ROLE_OPTIONS, VISIT_STATUS_OPTIONS } from "./atlasLabels";
import { ColorByToggle } from "./ColorByToggle";
import { ListPreferencesPanel } from "./ListPreferencesPanel";
import { listFilterOptions } from "./listFilters";
import { MultiSelectFilter, type MultiSelectOption } from "./MultiSelectFilter";
import {
  type AtlasViewState,
  type DerivedRoleFilter,
  hasActiveFilters,
  type VisitStatusFilter,
} from "./viewState";

interface AtlasFilterBarProps {
  viewState: AtlasViewState;
  accountLists: readonly AccountListFacetView[];
  categoryStats: readonly CategoryStatView[];
  totalCount: number | undefined;
  isSavingPreferences: boolean;
  onChange: (next: AtlasViewState) => void;
  onUpdatePreference: (request: ListPreferenceRequest) => void;
  onClear: () => void;
}

interface FilterSelectProps {
  testId: string;
  ariaLabel: string;
  emptyLabel: string;
  value: string;
  options: readonly { value: string; label: string }[];
  onChange: (value: string) => void;
}

const FIELD_CLASS =
  "h-8 cursor-pointer rounded-full border border-atlas-border bg-white/75 px-3 text-[13px] text-atlas-ink outline-none focus:border-atlas-accent";

function FilterSelect({
  testId,
  ariaLabel,
  emptyLabel,
  value,
  options,
  onChange,
}: FilterSelectProps) {
  return (
    <select
      data-testid={testId}
      aria-label={ariaLabel}
      value={value}
      onChange={(e) => onChange(e.target.value)}
      className={FIELD_CLASS}
    >
      <option value="">{emptyLabel}</option>
      {options.map((option) => (
        <option key={option.value} value={option.value}>
          {option.label}
        </option>
      ))}
    </select>
  );
}

function categoryOptions(categoryStats: readonly CategoryStatView[]): MultiSelectOption[] {
  const counts = new Map(categoryStats.map((stat) => [stat.category, stat.totalCount]));
  return CATEGORY_OPTIONS.map((option) => ({
    value: option.value,
    label: option.label,
    count: counts.get(option.value),
  }));
}

export function AtlasFilterBar({
  viewState,
  accountLists,
  categoryStats,
  totalCount,
  isSavingPreferences,
  onChange,
  onUpdatePreference,
  onClear,
}: AtlasFilterBarProps) {
  const filtersActive = hasActiveFilters(viewState);

  return (
    <div
      data-testid="atlas-filter-bar"
      className="pointer-events-auto flex flex-wrap items-center justify-center gap-2 rounded-2xl border border-atlas-border bg-atlas-surface px-3 py-1.5 text-[13px] shadow-sm backdrop-blur-md"
    >
      <label className="relative flex items-center">
        <Search
          className="pointer-events-none absolute left-2.5 h-3.5 w-3.5 text-atlas-muted"
          aria-hidden="true"
        />
        <input
          type="search"
          data-testid="filter-search"
          aria-label="Search places"
          placeholder="Search places, cities, notes..."
          value={viewState.q}
          onChange={(e) => onChange({ ...viewState, q: e.target.value })}
          className={`${FIELD_CLASS} w-44 pl-8 sm:w-52`}
        />
      </label>

      <FilterSelect
        testId="filter-status"
        ariaLabel="Filter by visit status"
        emptyLabel="All statuses"
        value={viewState.visitStatus}
        options={VISIT_STATUS_OPTIONS}
        onChange={(value) => onChange({ ...viewState, visitStatus: value as VisitStatusFilter })}
      />

      <FilterSelect
        testId="filter-role"
        ariaLabel="Filter by derived role"
        emptyLabel="All roles"
        value={viewState.derivedRole}
        options={DERIVED_ROLE_OPTIONS}
        onChange={(value) => onChange({ ...viewState, derivedRole: value as DerivedRoleFilter })}
      />

      <MultiSelectFilter
        testId="filter-category"
        ariaLabel="Filter by category"
        emptyLabel="All categories"
        options={categoryOptions(categoryStats)}
        selected={viewState.categories}
        onChange={(values) => onChange({ ...viewState, categories: values as PlaceCategory[] })}
      />

      <MultiSelectFilter
        testId="filter-list"
        ariaLabel="Filter by account or list"
        emptyLabel="All lists"
        options={listFilterOptions(accountLists)}
        selected={viewState.lists}
        onChange={(values) => onChange({ ...viewState, lists: values })}
      />

      <ColorByToggle
        value={viewState.colorBy}
        onChange={(colorBy) => onChange({ ...viewState, colorBy })}
      />

      <ListPreferencesPanel
        accountLists={accountLists}
        isSaving={isSavingPreferences}
        onUpdate={onUpdatePreference}
      />

      {typeof totalCount === "number" && (
        <span
          data-testid="places-count-badge"
          className="px-1.5 font-medium tabular-nums text-atlas-muted"
        >
          {totalCount} pins
        </span>
      )}

      {filtersActive && (
        <button
          type="button"
          data-testid="clear-filters-button"
          onClick={onClear}
          className="atlas-pill h-8 gap-1"
        >
          <X className="h-3.5 w-3.5" aria-hidden="true" />
          Clear
        </button>
      )}
    </div>
  );
}
