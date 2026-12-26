import { useEffect, useRef, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { motion, useReducedMotion } from 'motion/react';
import { ArrowRight, ChevronDown } from 'lucide-react';
import { BrandMark } from './components/BrandMark';
import { LegalModal, type LegalDocType } from './components/LegalModal';
import { AutomationCoreCanvas } from './components/three/AutomationCoreCanvas';
import { CHAPTERS, STORY_STOPS } from './data/chapters';

export function LandingPage() {
  const navigate = useNavigate();
  const prefersReducedMotion = useReducedMotion() ?? false;
  const storyContainerRef = useRef<HTMLDivElement | null>(null);
  const progressRef = useRef(0);
  const [activeStop, setActiveStop] = useState(0);
  const [legalDoc, setLegalDoc] = useState<LegalDocType>(null);
  const [scrolledPastHero, setScrolledPastHero] = useState(false);
  const [canvasOpacity, setCanvasOpacity] = useState(1);

  useEffect(() => {
    const sectionIds = STORY_STOPS.map((s) => s.id);
    let ticking = false;

    const updateProgress = () => {
      ticking = false;
      const scrollY = window.scrollY || document.documentElement.scrollTop || 0;
      const centers: number[] = [];
      const viewportCenter = scrollY + window.innerHeight * 0.5;

      sectionIds.forEach((id) => {
        const el = document.getElementById(id);
        if (el) {
          const rect = el.getBoundingClientRect();
          centers.push(rect.top + scrollY + rect.height * 0.5);
        }
      });

      if (centers.length < 2) return;

      let continuous = 0;
      if (viewportCenter <= centers[0]) {
        continuous = 0;
      } else if (viewportCenter >= centers[centers.length - 1]) {
        continuous = centers.length - 1;
      } else {
        for (let i = 0; i < centers.length - 1; i++) {
          const start = centers[i];
          const end = centers[i + 1];
          if (viewportCenter >= start && viewportCenter <= end) {
            continuous = i + (viewportCenter - start) / Math.max(1, end - start);
            break;
          }
        }
      }

      progressRef.current = continuous;
      const nearest = Math.round(continuous);
      setActiveStop((prev) => (prev === nearest ? prev : nearest));
      setScrolledPastHero(scrollY > 40);

      // Smoothly fade out the fixed 3D canvas once the user scrolls past Chapter 6 into the closing CTA
      const lastCenter = centers[centers.length - 1];
      const fadeStart = lastCenter + window.innerHeight * 0.18;
      const fadeEnd = lastCenter + window.innerHeight * 0.65;
      const fade =
        viewportCenter <= fadeStart
          ? 1
          : viewportCenter >= fadeEnd
            ? 0
            : 1 - (viewportCenter - fadeStart) / Math.max(1, fadeEnd - fadeStart);
      setCanvasOpacity((prev) => (Math.abs(prev - fade) < 0.01 ? prev : fade));
    };

    const onScroll = () => {
      if (!ticking) {
        ticking = true;
        requestAnimationFrame(updateProgress);
      }
    };

    updateProgress();
    window.addEventListener('scroll', onScroll, { passive: true });
    window.addEventListener('resize', onScroll, { passive: true });
    return () => {
      window.removeEventListener('scroll', onScroll);
      window.removeEventListener('resize', onScroll);
    };
  }, []);

  const scrollToStop = (id: string) => {
    const el = document.getElementById(id);
    if (el) {
      el.scrollIntoView({ behavior: prefersReducedMotion ? 'auto' : 'smooth', block: 'center' });
    }
  };

  return (
    <div
      className="relative min-h-screen oa-grid-bg text-[#F3F7F6]"
      style={{ fontFamily: '"Plus Jakarta Sans", ui-sans-serif, system-ui, sans-serif' }}
    >
      {/* Subtle fixed ambient teal/emerald radial washes */}
      <div className="pointer-events-none fixed inset-0 z-0 oa-ambient-glow" aria-hidden="true" />

      {/* Bulletproof FIXED 3D WebGL stage pinned in viewport across Hero + Chapters 1–6 */}
      <div
        className="pointer-events-none fixed inset-0 z-[1] overflow-hidden transition-opacity duration-200"
        style={{ opacity: canvasOpacity }}
        aria-hidden="true"
      >
        <AutomationCoreCanvas
          progressRef={progressRef}
          reducedMotion={prefersReducedMotion}
        />
        {/* Very soft top & bottom gradient scrims so text always keeps crisp contrast */}
        <div className="pointer-events-none absolute inset-x-0 top-0 h-28 bg-gradient-to-b from-[#0B1114]/75 to-transparent" />
        <div className="pointer-events-none absolute inset-x-0 bottom-0 h-28 bg-gradient-to-t from-[#0B1114]/80 to-transparent" />
      </div>

      {/* Sticky Top Navbar: Brand left + Single Emerald Sign In button right */}
      <header
        className={`fixed inset-x-0 top-0 z-40 border-b transition-colors duration-200 ${
          scrolledPastHero
            ? 'border-[#1F2D33] bg-[#0B1114]/90 backdrop-blur-md'
            : 'border-transparent bg-[#0B1114]/55 backdrop-blur-sm'
        }`}
      >
        <div className="mx-auto flex h-16 max-w-7xl items-center justify-between gap-8 px-6 lg:px-10">
          <button
            type="button"
            onClick={() => window.scrollTo({ top: 0, behavior: prefersReducedMotion ? 'auto' : 'smooth' })}
            className="flex shrink-0 items-center gap-3 whitespace-nowrap rounded-lg text-left focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#10D67E]"
          >
            <BrandMark size="sm" />
            <span className="text-[17px] font-bold tracking-tight text-[#F3F7F6]">
              OpenAutomate
            </span>
          </button>

          <button
            type="button"
            onClick={() => navigate('/login')}
            className="inline-flex shrink-0 items-center gap-2 whitespace-nowrap rounded-lg bg-[#10D67E] px-5 py-2 text-sm font-semibold text-[#071610] transition-colors duration-150 hover:bg-[#14C878] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#10D67E] focus-visible:ring-offset-2 focus-visible:ring-offset-[#0B1114]"
          >
            Sign In
          </button>
        </div>
      </header>

      {/* Discrete right-edge progress navigation rail (compact hairline ticks, label tooltip ONLY on hover so it never overlaps chapter cards) */}
      <nav
        aria-label="Story chapters"
        className="fixed right-4 top-1/2 z-30 hidden -translate-y-1/2 flex-col items-end gap-3.5 lg:flex"
      >
        {STORY_STOPS.map((stop, index) => {
          const isActive = activeStop === index;
          return (
            <button
              key={stop.id}
              type="button"
              onClick={() => scrollToStop(stop.id)}
              title={stop.label}
              aria-label={`Go to ${stop.label}`}
              aria-current={isActive ? 'step' : undefined}
              className="group relative flex items-center gap-2 py-1 focus-visible:outline-none"
            >
              <span className="pointer-events-none absolute right-9 whitespace-nowrap rounded-md border border-[#1F2D33] bg-[#0D1518]/95 px-2.5 py-1 text-[11px] font-medium text-[#F3F7F6] opacity-0 shadow-lg transition-opacity duration-150 group-hover:opacity-100">
                {stop.label}
              </span>
              <span
                className={`block h-[2px] rounded-full transition-all duration-300 ${
                  isActive
                    ? 'w-7 bg-[#10D67E]'
                    : 'w-3 bg-[#2B3E46] group-hover:w-5 group-hover:bg-[#00D4B5]'
                }`}
              />
            </button>
          );
        })}
      </nav>

      {/* Scrolling Story Content Layer overlaid directly above the fixed 3D stage */}
      <div ref={storyContainerRef} className="relative z-10">
        {/* HERO SECTION (0% scroll) */}
        <section
          id="hero"
          className="relative flex min-h-screen flex-col items-center justify-between px-6 pt-24 pb-8 text-center lg:px-10"
        >
          <motion.div
            initial={prefersReducedMotion ? false : { opacity: 0, y: 18 }}
            animate={{ opacity: 1, y: 0 }}
            transition={{ duration: 0.7, ease: [0.16, 1, 0.3, 1] }}
            className="mx-auto max-w-3xl"
          >
            <p className="font-mono text-[11px] font-medium tracking-[0.18em] text-[#00D4B5] uppercase">
              Unified Test Automation Workspace
            </p>
            <h1
              className="mt-3 text-[clamp(2.25rem,4.4vw,3.75rem)] font-bold leading-[1.08] tracking-tight text-[#F3F7F6]"
              style={{ textWrap: 'balance' }}
            >
              Automate confidently.{' '}
              <span className="bg-gradient-to-r from-[#00D4B5] to-[#10D67E] bg-clip-text text-transparent">
                Ship fearlessly.
              </span>
            </h1>
            <p className="mx-auto mt-3.5 max-w-xl text-base leading-relaxed text-[#8B9DA3]">
              Create, run, and maintain reliable web app tests in one visual workspace — no heavy
              coding required.
            </p>
          </motion.div>

          {/* Clean scroll cue anchored at bottom below the 3D Automation Core */}
          <button
            type="button"
            onClick={() => scrollToStop('record')}
            className="group mt-auto inline-flex flex-col items-center gap-2 rounded-lg px-3 py-2 text-[#8B9DA3] transition-colors hover:text-[#F3F7F6] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#10D67E]"
          >
            <span className="font-mono text-[10px] tracking-[0.18em] uppercase">
              Scroll to explore
            </span>
            <ChevronDown className="h-4 w-4 transition-transform duration-300 group-hover:translate-y-0.5" />
          </button>
        </section>

        {/* CHAPTERS 1–6 (Alternating Left / Right on Desktop, Stacked cleanly below 3D prism on Mobile) */}
        {CHAPTERS.map((chapter) => {
          const alignRight = chapter.align === 'right';
          return (
            <section
              key={chapter.id}
              id={chapter.id}
              className="relative flex min-h-[108vh] items-end px-6 pb-16 pt-28 lg:items-center lg:px-16 lg:pr-20 lg:py-24"
            >
              <div
                className={`mx-auto flex w-full max-w-6xl ${
                  alignRight ? 'lg:justify-end' : 'lg:justify-start'
                }`}
              >
                <motion.article
                  initial={prefersReducedMotion ? false : { opacity: 0, y: 28 }}
                  whileInView={{ opacity: 1, y: 0 }}
                  viewport={{ once: false, amount: 0.25 }}
                  transition={{ duration: 0.65, ease: [0.16, 1, 0.3, 1] }}
                  className="w-full max-w-[460px] rounded-2xl border border-[#1F2D33] bg-[#0D1518]/86 p-7 shadow-2xl shadow-black/45 sm:p-9"
                >
                  <div className="flex items-center gap-3 font-mono text-[11px] font-medium tracking-[0.16em] uppercase">
                    <span
                      className="tabular-nums"
                      style={{ color: chapter.accentHex }}
                    >
                      {chapter.indexLabel}
                    </span>
                    <span className="h-px w-6 bg-[#2A3D45]" aria-hidden="true" />
                    <span className="text-[#8B9DA3]">{chapter.eyebrow}</span>
                  </div>

                  <h2
                    className="mt-4 text-[clamp(1.65rem,2.6vw,2.25rem)] font-bold leading-[1.15] tracking-tight text-[#F3F7F6]"
                    style={{ textWrap: 'balance' }}
                  >
                    {chapter.title}
                  </h2>

                  <p className="mt-4 text-[15px] leading-[1.68] text-[#8B9DA3] sm:text-base">
                    {chapter.body}
                  </p>

                  {chapter.targets && (
                    <div className="mt-6 divide-y divide-[#1F2D33] border-t border-[#1F2D33]">
                      {chapter.targets.map((target) => (
                        <div key={target.id} className="py-3.5 first:pt-4 last:pb-0">
                          <div className="flex items-center gap-2.5">
                            <span
                              className="h-2 w-2 shrink-0 rounded-full"
                              style={{ backgroundColor: target.accentHex }}
                              aria-hidden="true"
                            />
                            <h3 className="text-sm font-semibold text-[#F3F7F6]">
                              {target.name}
                            </h3>
                          </div>
                          <p className="mt-1 pl-4.5 text-[13.5px] leading-relaxed text-[#8B9DA3]">
                            {target.description}
                          </p>
                        </div>
                      ))}
                    </div>
                  )}
                </motion.article>
              </div>
            </section>
          );
        })}
      </div>

      {/* CLOSING CTA SECTION */}
      <section className="relative z-20 border-t border-[#1F2D33] bg-[#0B1114] px-6 py-24 sm:py-32">
        <div className="mx-auto max-w-2xl rounded-2xl border border-[#1F2D33] bg-[#131C20] oa-card-hairline px-6 py-14 text-center sm:px-12 sm:py-16">
          <p className="font-mono text-[11px] font-medium tracking-[0.18em] text-[#00D4B5] uppercase">
            Workspace Access
          </p>
          <h2
            className="mt-4 text-[clamp(1.85rem,3.4vw,2.65rem)] font-bold leading-[1.12] tracking-tight text-[#F3F7F6]"
            style={{ textWrap: 'balance' }}
          >
            Ready to open your workspace?
          </h2>
          <p className="mx-auto mt-4 max-w-md text-[15px] leading-relaxed text-[#8B9DA3] sm:text-base">
            Access is managed by your workspace administrator. Sign in with your invited account to
            continue.
          </p>

          <div className="mt-8 flex justify-center">
            <button
              type="button"
              onClick={() => navigate('/login')}
              className="inline-flex items-center gap-2 rounded-lg bg-[#10D67E] px-7 py-3 text-sm font-semibold text-[#071610] transition-colors duration-150 hover:bg-[#14C878] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#10D67E] focus-visible:ring-offset-2 focus-visible:ring-offset-[#131C20]"
            >
              Sign In
              <ArrowRight className="h-4 w-4" aria-hidden="true" />
            </button>
          </div>
        </div>
      </section>

      {/* MINIMAL FOOTER MATCHING LOGIN SCREEN */}
      <footer className="relative z-20 border-t border-[#1F2D33] bg-[#0B1114] px-6 py-6 lg:px-10">
        <div className="mx-auto flex max-w-7xl flex-col items-center justify-between gap-4 text-xs text-[#8B9DA3] sm:flex-row">
          <p>OpenAutomate · Built for reliable test automation</p>
          <div className="flex items-center gap-6">
            <button
              type="button"
              onClick={() => setLegalDoc('terms')}
              className="transition-colors hover:text-[#F3F7F6] focus-visible:outline-none focus-visible:underline"
            >
              Terms
            </button>
            <button
              type="button"
              onClick={() => setLegalDoc('privacy')}
              className="transition-colors hover:text-[#F3F7F6] focus-visible:outline-none focus-visible:underline"
            >
              Privacy
            </button>
          </div>
        </div>
      </footer>

      <LegalModal doc={legalDoc} onClose={() => setLegalDoc(null)} />
    </div>
  );
}
