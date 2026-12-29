import React, { useEffect, useMemo, useRef, useState } from 'react';
import { BookOpen, Compass, Search, X } from 'lucide-react';
import { GLOSSARY_TERMS } from '../../../../data/architecture-guide/decisions-extensions/glossaryCatalog';
import { SECTION_PLAIN_LANGUAGE_GUIDES } from '../../../../data/architecture-guide/sectionPlainLanguageGuides';

export interface GlobalGuideSearchProps {
  onNavigateTab: (tabId: string) => void;
  onOpenGlossaryTerm: (termId: string) => void;
}

/**
 * Guide-wide search bar (Cmd/Ctrl+K) across all 17 content sections and all Glossary terms.
 */
export const GlobalGuideSearch: React.FC<GlobalGuideSearchProps> = ({
  onNavigateTab,
  onOpenGlossaryTerm,
}) => {
  const [query, setQuery] = useState('');
  const [focused, setFocused] = useState(false);
  const inputRef = useRef<HTMLInputElement>(null);
  const containerRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    const onKeyDown = (event: KeyboardEvent) => {
      if ((event.metaKey || event.ctrlKey) && event.key.toLowerCase() === 'k') {
        event.preventDefault();
        inputRef.current?.focus();
        setFocused(true);
      } else if (event.key === 'Escape' && focused) {
        setFocused(false);
        inputRef.current?.blur();
      }
    };
    const onClickOutside = (event: MouseEvent) => {
      if (containerRef.current && !containerRef.current.contains(event.target as Node)) {
        setFocused(false);
      }
    };
    window.addEventListener('keydown', onKeyDown);
    document.addEventListener('mousedown', onClickOutside);
    return () => {
      window.removeEventListener('keydown', onKeyDown);
      document.removeEventListener('mousedown', onClickOutside);
    };
  }, [focused]);

  const results = useMemo(() => {
    const q = query.trim().toLowerCase();
    if (!q) return { sections: [], terms: [] };

    const sections = Object.values(SECTION_PLAIN_LANGUAGE_GUIDES)
      .filter(
        (g) =>
          g.title.toLowerCase().includes(q) ||
          g.plainSummary.toLowerCase().includes(q) ||
          g.whyItExists.toLowerCase().includes(q) ||
          g.sectionTabId.toLowerCase().includes(q)
      )
      .slice(0, 6);

    const terms = GLOSSARY_TERMS.filter(
      (t) =>
        t.term.toLowerCase().includes(q) ||
        (t.acronym && t.acronym.toLowerCase().includes(q)) ||
        t.definition.toLowerCase().includes(q) ||
        t.openAutomateMeaning.toLowerCase().includes(q)
    ).slice(0, 6);

    return { sections, terms };
  }, [query]);

  const showDropdown = focused && query.trim().length > 0;

  return (
    <div ref={containerRef} className="relative w-full lg:w-80 shrink-0">
      <div className="relative flex items-center">
        <Search className="pointer-events-none absolute left-3 h-3.5 w-3.5 text-muted-foreground" aria-hidden="true" />
        <input
          ref={inputRef}
          type="search"
          value={query}
          onChange={(e) => setQuery(e.target.value)}
          onFocus={() => setFocused(true)}
          placeholder="Search all 18 sections & glossary... (⌘K)"
          aria-label="Search Architecture Guide sections and glossary"
          className="w-full rounded-xl border border-border/80 bg-background/80 py-2 pl-8 pr-8 text-xs text-foreground placeholder:text-muted-foreground focus:border-primary/60 focus:outline-none focus:ring-2 focus:ring-primary/30"
        />
        {query && (
          <button
            type="button"
            onClick={() => setQuery('')}
            aria-label="Clear guide search"
            className="absolute right-2 rounded p-0.5 text-muted-foreground hover:text-foreground cursor-pointer"
          >
            <X className="h-3.5 w-3.5" aria-hidden="true" />
          </button>
        )}
      </div>

      {showDropdown && (
        <div
          role="region"
          aria-label="Global guide search results"
          className="absolute right-0 top-full z-50 mt-2 w-full sm:w-[28rem] rounded-xl border border-border bg-popover p-3 shadow-2xl space-y-3"
        >
          {results.sections.length === 0 && results.terms.length === 0 ? (
            <p className="text-xs text-muted-foreground py-2 text-center">
              No matching guide sections or glossary terms for &ldquo;{query}&rdquo;.
            </p>
          ) : (
            <>
              {results.sections.length > 0 && (
                <div className="space-y-1">
                  <p className="text-[10px] font-semibold uppercase tracking-wider text-muted-foreground px-1">
                    Guide Sections
                  </p>
                  {results.sections.map((sec) => (
                    <button
                      key={sec.sectionTabId}
                      type="button"
                      onClick={() => {
                        onNavigateTab(sec.sectionTabId);
                        setFocused(false);
                      }}
                      className="w-full flex items-start gap-2 rounded-lg p-2 text-left hover:bg-muted/60 transition-colors cursor-pointer"
                    >
                      <Compass className="h-3.5 w-3.5 mt-0.5 shrink-0 text-primary" aria-hidden="true" />
                      <div className="min-w-0">
                        <p className="text-xs font-semibold text-foreground truncate">{sec.title}</p>
                        <p className="text-[11px] text-muted-foreground line-clamp-1">{sec.plainSummary}</p>
                      </div>
                    </button>
                  ))}
                </div>
              )}

              {results.terms.length > 0 && (
                <div className="space-y-1 border-t border-border/60 pt-2">
                  <p className="text-[10px] font-semibold uppercase tracking-wider text-muted-foreground px-1">
                    Glossary Terms &amp; Acronyms
                  </p>
                  {results.terms.map((term) => (
                    <button
                      key={term.id}
                      type="button"
                      onClick={() => {
                        onOpenGlossaryTerm(term.id);
                        setFocused(false);
                      }}
                      className="w-full flex items-start gap-2 rounded-lg p-2 text-left hover:bg-muted/60 transition-colors cursor-pointer"
                    >
                      <BookOpen className="h-3.5 w-3.5 mt-0.5 shrink-0 text-cyan-400" aria-hidden="true" />
                      <div className="min-w-0">
                        <p className="text-xs font-semibold text-foreground truncate">
                          {term.term}
                          {term.acronym ? (
                            <span className="ml-1.5 font-mono text-[10px] text-cyan-700 dark:text-cyan-300">
                              ({term.acronym})
                            </span>
                          ) : null}
                        </p>
                        <p className="text-[11px] text-muted-foreground line-clamp-1">{term.definition}</p>
                      </div>
                    </button>
                  ))}
                </div>
              )}
            </>
          )}
        </div>
      )}
    </div>
  );
};
