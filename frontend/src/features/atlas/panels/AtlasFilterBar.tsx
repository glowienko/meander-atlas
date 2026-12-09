import { Filter, ListChecks, LocateFixed, SlidersHorizontal, X } from "lucide-react";
import type {
  CategoryStatView,
  DeleteListRequest,
  ListFacetView,
  ListPreferenceRequest,
  MergeListRequest,
  PlaceCategory,
} from "../../../api/client";
import { ListPreferencesPanel } from "../lists/ListPreferencesPanel";
import { listFilterOptions } from "../lists/listFilters";
import { ColorByToggle } from "../map/ColorByToggle";
import { CATEGORY_OPTIONS, DERIVED_ROLE_OPTIONS, VISIT_STATUS_OPTIONS } from "../state/atlasLabels";
import {
  type AtlasViewState,
  type DerivedRoleFilter,
  hasActiveFilters,
  type VisitStatusFilter,
} from "../state/viewState";
import { MultiSelectFilter, type MultiSelectOption } from "./MultiSelectFilter";

interface AtlasFilterBarProps {
  viewState: AtlasViewState;
  lists: readonly ListFacetView[];
  categoryStats: readonly CategoryStatView[];
  totalCount: number | undefined;
  isSavingPreferences: boolean;
  onChange: (next: AtlasViewState) => void;
  onUpdatePreference: (request: ListPreferenceRequest) => void;
  onMergeList?: (request: MergeListRequest) => void;
  onDeleteList?: (request: DeleteListRequest) => void;
  onClear: () => void;
  onFitFiltered?: () => void;
  onBulkEditFiltered?: () => void;
}

const MAX_BULK_FILTER_PLACES = 200;

interface FilterSelectProps {
  testId: string;
  ariaLabel: string;
  emptyLabel: string;
  hint: string;
  value: string;
  options: readonly { value: string; label: string }[];
  onChange: (value: string) => void;
}

const FIELD_CLASS =
  "h-7 cursor-pointer rounded-full border border-atlas-border bg-white/75 px-2 text-[12.5px] text-atlas-ink outline-none focus:border-atlas-accent";

function FilterSelect({
  testId,
  ariaLabel,
  emptyLabel,
  hint,
  value,
  options,
  onChange,
}: FilterSelectProps) {
  return (
    <select
      data-testid={testId}
      aria-label={ariaLabel}
      title={hint}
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
  lists,
  categoryStats,
  totalCount,
  isSavingPreferences,
  onChange,
  onUpdatePreference,
  onMergeList,
  onDeleteList,
  onClear,
  onFitFiltered,
  onBulkEditFiltered,
}: AtlasFilterBarProps) {
  const filtersActive = hasActiveFilters(viewState);

  return (
    <div
      data-testid="atlas-filter-bar"
      className="pointer-events-auto flex flex-wrap items-center justify-center gap-1 rounded-2xl border border-atlas-border bg-atlas-surface px-2 py-1 text-[12.5px] shadow-sm backdrop-blur-md"
    >
      <span className="hidden items-center gap-1 pr-0.5 text-[11px] font-semibold tracking-wide text-atlas-muted uppercase 2xl:inline-flex">
        <SlidersHorizontal className="h-3 w-3" aria-hidden="true" />
        Filter pins
      </span>

      <label className="relative flex items-center">
        <Filter
          className="pointer-events-none absolute left-2.5 h-3 w-3 text-atlas-muted"
          aria-hidden="true"
        />
        <input
          type="search"
          data-testid="filter-search"
          aria-label="Filter saved pins"
          placeholder="Filter by name or note…"
          value={viewState.q}
          onChange={(e) => onChange({ ...viewState, q: e.target.value })}
          className={`${FIELD_CLASS} w-32 pl-7 sm:w-36`}
        />
      </label>

      <FilterSelect
        testId="filter-status"
        ariaLabel="Filter by visit status"
        emptyLabel="All statuses"
        hint="Visit state: visited, unvisited, or needs triage"
        value={viewState.visitStatus}
        options={VISIT_STATUS_OPTIONS}
        onChange={(value) => onChange({ ...viewState, visitStatus: value as VisitStatusFilter })}
      />

      <FilterSelect
        testId="filter-role"
        ariaLabel="Filter by derived role"
        emptyLabel="All roles"
        hint="Role: must-see somewhere, favorite, backlog, or visited"
        value={viewState.derivedRole}
        options={DERIVED_ROLE_OPTIONS}
        onChange={(value) => onChange({ ...viewState, derivedRole: value as DerivedRoleFilter })}
      />

      <MultiSelectFilter
        testId="filter-category"
        ariaLabel="Filter by category"
        emptyLabel="All categories"
        hint="Place category filter — pick any number of categories"
        options={categoryOptions(categoryStats)}
        selected={viewState.categories}
        onChange={(values) => onChange({ ...viewState, categories: values as PlaceCategory[] })}
      />

      <MultiSelectFilter
        testId="filter-list"
        ariaLabel="Filter by list"
        emptyLabel="All lists"
        hint="Saved-list membership filter — pick any number of lists"
        options={listFilterOptions(lists)}
        selected={viewState.lists}
        onChange={(values) => onChange({ ...viewState, lists: values })}
      />

      <ColorByToggle
        value={viewState.colorBy}
        onChange={(colorBy) => onChange({ ...viewState, colorBy })}
      />

      <ListPreferencesPanel
        lists={lists}
        isSaving={isSavingPreferences}
        onUpdate={onUpdatePreference}
        onMergeList={onMergeList}
        onDeleteList={onDeleteList}
      />

      {typeof totalCount === "number" && (
        <span
          data-testid="places-count-badge"
          className="px-1 font-medium tabular-nums text-atlas-muted"
        >
          {totalCount} pins
        </span>
      )}

      {filtersActive && typeof totalCount === "number" && totalCount > 0 && onFitFiltered && (
        <button
          type="button"
          data-testid="fit-filtered-button"
          onClick={onFitFiltered}
          className="atlas-pill h-7 gap-1 border-atlas-accent/35 bg-atlas-accent-soft px-2 text-[12px] font-semibold text-atlas-accent"
        >
          <LocateFixed className="h-3 w-3" aria-hidden="true" />
          Show on map
        </button>
      )}

      {filtersActive &&
        typeof totalCount === "number" &&
        totalCount > 0 &&
        totalCount <= MAX_BULK_FILTER_PLACES &&
        onBulkEditFiltered && (
          <button
            type="button"
            data-testid="bulk-filtered-button"
            onClick={onBulkEditFiltered}
            className="atlas-pill h-7 gap-1 px-2 text-[12px]"
          >
            <ListChecks className="h-3 w-3" aria-hidden="true" />
            Bulk edit
          </button>
        )}

      {filtersActive && (
        <button
          type="button"
          data-testid="clear-filters-button"
          onClick={onClear}
          className="atlas-pill h-7 gap-1 px-2 text-[12px]"
        >
          <X className="h-3 w-3" aria-hidden="true" />
          Clear
        </button>
      )}
    </div>
  );
}
