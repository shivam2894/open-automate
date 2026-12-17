import React from 'react';
import {
  AlertCircle,
  ChevronDown,
  ChevronUp,
  Layers,
  Plus,
  Trash2,
} from 'lucide-react';
import {
  ComparisonOperator,
  ConditionClause,
  ConditionGroup,
  ConditionType,
  LogicalOperator,
  ValidationIssue,
} from '../../types';
import {
  COMPARISON_OPERATORS,
  getPredicateDefinition,
  PHASE2_CONDITION_PREDICATES,
} from '../../utils/testNodeTree';

interface ConditionClauseBuilderProps {
  condition?: ConditionGroup;
  availableObjects: Array<{ id: string; name: string }>;
  issues?: ValidationIssue[];
  depth?: number;
  onChange: (nextCondition: ConditionGroup) => void;
  onRemoveGroup?: () => void;
}

const MAX_REGEX_LENGTH = 512;
const REDOS_PATTERN = /\((?:[^()]*[+*]|[^()]*\{\d+,\d*\})[^()]*\)\s*(?:[+*]|\{\d+,\d*\})/;

function getRegexWarning(pattern?: string): string | null {
  if (!pattern || pattern.includes('${')) return null;
  if (pattern.length > MAX_REGEX_LENGTH) {
    return `Regex exceeds max length (${MAX_REGEX_LENGTH})`;
  }
  if (REDOS_PATTERN.test(pattern)) {
    return 'Unsafe regex (nested quantifiers risk ReDoS)';
  }
  try {
    new RegExp(pattern);
    return null;
  } catch (e: any) {
    return `Invalid regex: ${e?.message || 'syntax error'}`;
  }
}

/**
 * Recursive compound ConditionGroup builder supporting ALL (AND), ANY (OR),
 * NOT (negated), nested groups, variable/numeric comparisons, and regex validation.
 */
export const ConditionClauseBuilder: React.FC<ConditionClauseBuilderProps> = ({
  condition,
  availableObjects,
  issues = [],
  depth = 0,
  onChange,
  onRemoveGroup,
}) => {
  const group: ConditionGroup = {
    operator: condition?.operator || 'AND',
    negated: Boolean(condition?.negated),
    clauses:
      condition?.clauses && condition.clauses.length > 0
        ? condition.clauses
        : condition?.nestedGroups && condition.nestedGroups.length > 0
        ? []
        : [{ conditionType: 'ELEMENT_VISIBLE', objectId: '' }],
    nestedGroups: condition?.nestedGroups || [],
  };

  const clauses = group.clauses || [];
  const nestedGroups = group.nestedGroups || [];

  const emitGroup = (patch: Partial<ConditionGroup>) => {
    onChange({
      ...group,
      ...patch,
    });
  };

  const updateClauseAt = (idx: number, patch: Partial<ConditionClause>) => {
    const curr = clauses[idx];
    const nextType = patch.conditionType ?? curr.conditionType;
    const nextDef = getPredicateDefinition(nextType);
    const updated: ConditionClause = {
      ...curr,
      ...patch,
      conditionType: nextType,
    };
    if (!nextDef.requiresObject) {
      delete updated.objectId;
    } else if (!updated.objectId && availableObjects.length > 0 && patch.conditionType) {
      updated.objectId = availableObjects[0].id;
    }
    if (!nextDef.requiresAttribute) {
      delete updated.attributeName;
    }
    if (!nextDef.requiresVariable) {
      delete updated.variableName;
    }
    if (!nextDef.requiresOperator) {
      delete updated.operator;
    } else if (!updated.operator) {
      updated.operator = 'EQUALS';
    }
    if (
      !nextDef.requiresExpectedValue ||
      updated.operator === 'IS_EMPTY' ||
      updated.operator === 'IS_NOT_EMPTY'
    ) {
      delete updated.expectedValue;
    }

    const nextClauses = [...clauses];
    nextClauses[idx] = updated;
    emitGroup({ clauses: nextClauses });
  };

  const addClause = () => {
    emitGroup({
      clauses: [
        ...clauses,
        {
          conditionType: 'ELEMENT_VISIBLE',
          objectId: availableObjects[0]?.id || '',
        },
      ],
    });
  };

  const removeClause = (idx: number) => {
    if (clauses.length <= 1 && nestedGroups.length === 0) return;
    emitGroup({ clauses: clauses.filter((_, i) => i !== idx) });
  };

  const moveClause = (idx: number, dir: 'up' | 'down') => {
    const target = dir === 'up' ? idx - 1 : idx + 1;
    if (target < 0 || target >= clauses.length) return;
    const copy = [...clauses];
    const [moved] = copy.splice(idx, 1);
    copy.splice(target, 0, moved);
    emitGroup({ clauses: copy });
  };

  const addNestedGroup = () => {
    if (depth >= 5) return;
    emitGroup({
      nestedGroups: [
        ...nestedGroups,
        {
          operator: group.operator === 'AND' ? 'OR' : 'AND',
          negated: false,
          clauses: [{ conditionType: 'ELEMENT_VISIBLE', objectId: availableObjects[0]?.id || '' }],
          nestedGroups: [],
        },
      ],
    });
  };

  const updateNestedGroupAt = (idx: number, nextNested: ConditionGroup) => {
    const copy = [...nestedGroups];
    copy[idx] = nextNested;
    emitGroup({ nestedGroups: copy });
  };

  const removeNestedGroupAt = (idx: number) => {
    if (clauses.length === 0 && nestedGroups.length <= 1) return;
    emitGroup({ nestedGroups: nestedGroups.filter((_, i) => i !== idx) });
  };

  return (
    <div
      data-testid={`condition-group-d${depth}`}
      className={`space-y-2.5 ${
        depth > 0
          ? 'p-2.5 rounded-lg border border-indigo-500/30 bg-card/85 ml-2'
          : ''
      }`}
    >
      {/* Group Header: ALL (AND) / ANY (OR) / NOT */}
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div className="flex items-center gap-2 flex-wrap">
          <select
            aria-label={`Group Logical Operator (depth ${depth})`}
            value={group.operator || 'AND'}
            onChange={(e) => emitGroup({ operator: e.target.value as LogicalOperator })}
            className="px-2 py-1 bg-card border border-border rounded text-[11px] font-bold text-indigo-300 focus:outline-none focus:border-indigo-400"
          >
            <option value="AND">ALL (AND)</option>
            <option value="OR">ANY (OR)</option>
          </select>

          <label className="inline-flex items-center gap-1 text-[11px] text-foreground/85 cursor-pointer px-2 py-0.5 rounded bg-card/85 border border-border">
            <input
              type="checkbox"
              aria-label={`Negate Group (NOT) (depth ${depth})`}
              checked={Boolean(group.negated)}
              onChange={(e) => emitGroup({ negated: e.target.checked })}
              className="rounded border-border bg-card text-rose-500"
            />
            <span className="font-semibold text-rose-300">NOT</span>
          </label>
        </div>

        <div className="flex items-center gap-1.5">
          <button
            type="button"
            onClick={addClause}
            className="inline-flex items-center gap-1 px-2 py-0.5 rounded text-[11px] bg-surface-raised hover:bg-surface-raised text-foreground border border-border"
          >
            <Plus className="w-3 h-3" />
            <span>Add Clause</span>
          </button>
          {depth < 5 && (
            <button
              type="button"
              onClick={addNestedGroup}
              className="inline-flex items-center gap-1 px-2 py-0.5 rounded text-[11px] bg-indigo-950/60 hover:bg-indigo-900/60 text-indigo-300 border border-indigo-700/50"
            >
              <Layers className="w-3 h-3" />
              <span>Add Group</span>
            </button>
          )}
          {onRemoveGroup && (
            <button
              type="button"
              onClick={onRemoveGroup}
              className="p-1 rounded text-muted-foreground hover:text-red-400 hover:bg-red-500/10"
              aria-label="Remove nested group"
            >
              <Trash2 className="w-3.5 h-3.5" />
            </button>
          )}
        </div>
      </div>

      {/* Clauses */}
      <div className="space-y-2">
        {clauses.map((clause, idx) => {
          const def = getPredicateDefinition(clause.conditionType);
          const showExpected =
            def.requiresExpectedValue &&
            clause.operator !== 'IS_EMPTY' &&
            clause.operator !== 'IS_NOT_EMPTY';
          const isRegex = def.isRegex || clause.operator === 'MATCHES_REGEX';
          const regexWarn = isRegex ? getRegexWarning(clause.expectedValue) : null;

          return (
            <div
              key={idx}
              className="p-2.5 rounded-lg border border-border bg-card/85 space-y-2"
            >
              <div className="flex items-center justify-between gap-2">
                <div className="flex items-center gap-2">
                  <span className="text-[10px] font-mono text-muted-foreground">#{idx + 1}</span>
                  <label className="inline-flex items-center gap-1 text-[10px] text-foreground/85 cursor-pointer">
                    <input
                      type="checkbox"
                      aria-label={`Negate Clause ${idx + 1}`}
                      checked={Boolean(clause.negated)}
                      onChange={(e) => updateClauseAt(idx, { negated: e.target.checked })}
                      className="rounded border-border bg-card text-rose-500"
                    />
                    <span>NOT</span>
                  </label>
                </div>

                <div className="flex items-center gap-1">
                  {clauses.length > 1 && (
                    <>
                      <button
                        type="button"
                        onClick={() => moveClause(idx, 'up')}
                        disabled={idx === 0}
                        className="p-0.5 text-muted-foreground hover:text-foreground disabled:opacity-25"
                        title="Move clause up"
                      >
                        <ChevronUp className="w-3.5 h-3.5" />
                      </button>
                      <button
                        type="button"
                        onClick={() => moveClause(idx, 'down')}
                        disabled={idx === clauses.length - 1}
                        className="p-0.5 text-muted-foreground hover:text-foreground disabled:opacity-25"
                        title="Move clause down"
                      >
                        <ChevronDown className="w-3.5 h-3.5" />
                      </button>
                    </>
                  )}
                  {(clauses.length > 1 || nestedGroups.length > 0) && (
                    <button
                      type="button"
                      onClick={() => removeClause(idx)}
                      className="p-0.5 text-muted-foreground hover:text-red-400"
                      aria-label={`Remove Clause ${idx + 1}`}
                    >
                      <Trash2 className="w-3.5 h-3.5" />
                    </button>
                  )}
                </div>
              </div>

              <div className="grid grid-cols-1 md:grid-cols-3 gap-2.5">
                <div>
                  <label className="block text-[10px] font-semibold uppercase tracking-wider text-muted-foreground mb-1">
                    Condition Predicate
                  </label>
                  <select
                    aria-label="Condition Predicate"
                    value={clause.conditionType}
                    onChange={(e) =>
                      updateClauseAt(idx, { conditionType: e.target.value as ConditionType })
                    }
                    className="w-full px-2.5 py-1.5 bg-card border border-border rounded-lg text-xs text-foreground focus:outline-none focus:border-brand-500"
                  >
                    {PHASE2_CONDITION_PREDICATES.map((pred) => (
                      <option key={pred.value} value={pred.value}>
                        {pred.label}
                      </option>
                    ))}
                  </select>
                </div>

                {def.requiresVariable && (
                  <div>
                    <label className="block text-[10px] font-semibold uppercase tracking-wider text-muted-foreground mb-1">
                      Variable Name
                    </label>
                    <input
                      type="text"
                      aria-label="Condition Variable Name"
                      value={clause.variableName || ''}
                      onChange={(e) => updateClauseAt(idx, { variableName: e.target.value })}
                      placeholder="e.g. orderStatus or data.tier"
                      className="w-full px-2.5 py-1.5 bg-card border border-border rounded-lg text-xs text-foreground placeholder:text-muted-foreground focus:outline-none focus:border-brand-500"
                    />
                  </div>
                )}

                {def.requiresObject && (
                  <div>
                    <label className="block text-[10px] font-semibold uppercase tracking-wider text-muted-foreground mb-1">
                      Target Object
                    </label>
                    <select
                      aria-label="Condition Target Object"
                      value={clause.objectId || ''}
                      onChange={(e) => updateClauseAt(idx, { objectId: e.target.value })}
                      className="w-full px-2.5 py-1.5 bg-card border border-border rounded-lg text-xs text-foreground focus:outline-none focus:border-brand-500"
                    >
                      <option value="">-- Select Object --</option>
                      {availableObjects.map((obj) => (
                        <option key={obj.id} value={obj.id}>
                          {obj.name}
                        </option>
                      ))}
                    </select>
                  </div>
                )}

                {def.requiresOperator && (
                  <div>
                    <label className="block text-[10px] font-semibold uppercase tracking-wider text-muted-foreground mb-1">
                      Operator
                    </label>
                    <select
                      aria-label="Condition Operator"
                      value={clause.operator || 'EQUALS'}
                      onChange={(e) =>
                        updateClauseAt(idx, { operator: e.target.value as ComparisonOperator })
                      }
                      className="w-full px-2.5 py-1.5 bg-card border border-border rounded-lg text-xs text-foreground focus:outline-none focus:border-brand-500"
                    >
                      {COMPARISON_OPERATORS.map((op) => (
                        <option key={op.value} value={op.value}>
                          {op.label}
                        </option>
                      ))}
                    </select>
                  </div>
                )}

                {def.requiresAttribute && (
                  <div>
                    <label className="block text-[10px] font-semibold uppercase tracking-wider text-muted-foreground mb-1">
                      Attribute Name
                    </label>
                    <input
                      type="text"
                      aria-label="Condition Attribute Name"
                      value={clause.attributeName || ''}
                      onChange={(e) => updateClauseAt(idx, { attributeName: e.target.value })}
                      placeholder="e.g. aria-expanded, href, data-state"
                      className="w-full px-2.5 py-1.5 bg-card border border-border rounded-lg text-xs text-foreground placeholder:text-muted-foreground focus:outline-none focus:border-brand-500"
                    />
                  </div>
                )}

                {showExpected && (
                  <div>
                    <label className="block text-[10px] font-semibold uppercase tracking-wider text-muted-foreground mb-1">
                      Expected Value
                    </label>
                    <input
                      type="text"
                      aria-label="Condition Expected Value"
                      value={clause.expectedValue || ''}
                      onChange={(e) => updateClauseAt(idx, { expectedValue: e.target.value })}
                      placeholder={def.expectedValuePlaceholder || 'Expected value...'}
                      className="w-full px-2.5 py-1.5 bg-card border border-border rounded-lg text-xs text-foreground placeholder:text-muted-foreground focus:outline-none focus:border-brand-500"
                    />
                  </div>
                )}
              </div>

              {regexWarn && (
                <div className="flex items-center gap-1.5 text-[11px] text-amber-300 bg-amber-950/40 border border-amber-700/50 rounded px-2 py-1">
                  <AlertCircle className="w-3.5 h-3.5 text-amber-400 shrink-0" />
                  <span>{regexWarn}</span>
                </div>
              )}
            </div>
          );
        })}
      </div>

      {/* Nested Groups */}
      {nestedGroups.map((nested, nIdx) => (
        <ConditionClauseBuilder
          key={nIdx}
          condition={nested}
          availableObjects={availableObjects}
          depth={depth + 1}
          onChange={(nextNested) => updateNestedGroupAt(nIdx, nextNested)}
          onRemoveGroup={
            clauses.length > 0 || nestedGroups.length > 1
              ? () => removeNestedGroupAt(nIdx)
              : undefined
          }
        />
      ))}

      {issues.length > 0 && (
        <div className="space-y-1">
          {issues.map((issue, idx) => (
            <div
              key={idx}
              className="flex items-center gap-1.5 text-[11px] text-red-300 bg-red-950/40 border border-red-700/50 rounded px-2 py-1"
            >
              <AlertCircle className="w-3.5 h-3.5 text-red-400 flex-shrink-0" />
              <span>{issue.message}</span>
            </div>
          ))}
        </div>
      )}
    </div>
  );
};
