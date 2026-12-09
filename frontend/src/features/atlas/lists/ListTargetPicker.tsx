import { useMemo, useState } from "react";
import type { ListFacetView, ListKind } from "../../../api/client";

const CREATE_NEW_LIST_SENTINEL = "__CREATE_NEW__";

export interface ListTarget {
  listName: string;
  listKind: ListKind;
}

function resolveListTarget(editableLists: readonly ListFacetView[], listName: string): ListTarget {
  const facet = editableLists.find((candidate) => candidate.listName === listName);
  return { listName, listKind: facet?.listKind ?? "CUSTOM" };
}

export function useListTargetPicker(
  lists: readonly ListFacetView[],
  createLabel?: string,
  excludeReview = true,
) {
  const editableLists = useMemo(
    () => (excludeReview ? lists.filter((facet) => facet.listKind !== "REVIEW") : lists),
    [lists, excludeReview],
  );
  const [selectedOption, setSelectedOption] = useState(() =>
    createLabel === undefined ? (editableLists[0]?.listName ?? "") : CREATE_NEW_LIST_SENTINEL,
  );
  const [newListName, setNewListName] = useState("");
  const hasSelectedOption = editableLists.some((facet) => facet.listName === selectedOption);
  const effectiveOption =
    createLabel === undefined
      ? hasSelectedOption
        ? selectedOption
        : (editableLists[0]?.listName ?? "")
      : selectedOption === CREATE_NEW_LIST_SENTINEL || hasSelectedOption
        ? selectedOption
        : CREATE_NEW_LIST_SENTINEL;
  const creatingNew = createLabel !== undefined && effectiveOption === CREATE_NEW_LIST_SENTINEL;
  const targetListName =
    createLabel === undefined
      ? (newListName.trim() || effectiveOption).trim()
      : creatingNew
        ? newListName.trim()
        : effectiveOption;
  const target = resolveListTarget(editableLists, targetListName);
  const selectList = (listName: string) => {
    setSelectedOption(listName);
    if (createLabel === undefined) {
      setNewListName("");
    }
  };
  return {
    editableLists,
    creatingNew,
    target,
    selectValue: effectiveOption,
    selectList,
    newNameValue: newListName,
    typeNewName: setNewListName,
    resetNewName: () => setNewListName(""),
  };
}

interface ListTargetPickerProps {
  picker: ReturnType<typeof useListTargetPicker>;
  disabled: boolean;
  createLabel?: string;
  showCounts?: boolean;
  testId: string;
  ariaLabel: string;
  className: string;
}

export function ListTargetPicker({
  picker,
  disabled,
  createLabel,
  showCounts = false,
  testId,
  ariaLabel,
  className,
}: ListTargetPickerProps) {
  return (
    <select
      data-testid={testId}
      aria-label={ariaLabel}
      disabled={disabled}
      value={picker.selectValue}
      onChange={(event) => picker.selectList(event.target.value)}
      className={className}
    >
      {createLabel !== undefined && <option value={CREATE_NEW_LIST_SENTINEL}>{createLabel}</option>}
      {picker.editableLists.map((facet) => (
        <option key={facet.listName} value={facet.listName}>
          {facet.listName}
          {showCounts ? ` (${facet.placeCount})` : ""}
        </option>
      ))}
    </select>
  );
}

interface ListTargetNewNameInputProps {
  picker: ReturnType<typeof useListTargetPicker>;
  disabled: boolean;
  testId: string;
  ariaLabel: string;
  placeholder: string;
  className: string;
  maxLength?: number;
}

export function ListTargetNewNameInput({
  picker,
  disabled,
  testId,
  ariaLabel,
  placeholder,
  className,
  maxLength,
}: ListTargetNewNameInputProps) {
  return (
    <input
      type="text"
      data-testid={testId}
      aria-label={ariaLabel}
      placeholder={placeholder}
      disabled={disabled}
      value={picker.newNameValue}
      onChange={(event) => picker.typeNewName(event.target.value)}
      maxLength={maxLength}
      className={className}
    />
  );
}
