import { IconChevronLeft, IconChevronRight, IconScroll } from './Icons';

interface CodexOverlayProps {
  bookName: string;
  bookShortName: string;
  chapterNumber: number;
  spreadIndex: number;
  spreadCount: number;
  verseRangeLabel: string;
  tiltEnabled: boolean;
  onPrevSpread: () => void;
  onNextSpread: () => void;
  onToggleTilt: () => void;
  onSwitchToScroll: () => void;
}

export function CodexOverlay({
  bookShortName,
  chapterNumber,
  spreadIndex,
  spreadCount,
  verseRangeLabel,
  tiltEnabled,
  onPrevSpread,
  onNextSpread,
  onToggleTilt,
  onSwitchToScroll,
}: CodexOverlayProps) {
  return (
    <div className="codex-overlay" aria-label="3D Codex controls">
      {/* Subtle invisible edge click zones for natural page turning */}
      <button
        type="button"
        className="codex-edge codex-edge--left"
        aria-label="Turn to previous page"
        onClick={onPrevSpread}
      >
        <span className="codex-edge__hint">
          <IconChevronLeft size={20} />
        </span>
      </button>

      <button
        type="button"
        className="codex-edge codex-edge--right"
        aria-label="Turn to next page"
        onClick={onNextSpread}
      >
        <span className="codex-edge__hint">
          <IconChevronRight size={20} />
        </span>
      </button>

      {/* Minimal architectural status strip along bottom */}
      <div className="codex-status-strip">
        <button
          type="button"
          className="editorial-btn editorial-btn--compact"
          onClick={onPrevSpread}
          aria-label="Previous spread"
        >
          <IconChevronLeft size={14} />
        </button>

        <span className="codex-status-strip__meta">
          {verseRangeLabel || `${bookShortName} ${chapterNumber}`}
          <span className="codex-status-strip__sep">·</span>
          Spread {spreadIndex + 1} / {spreadCount}
        </span>

        <button
          type="button"
          className="editorial-btn editorial-btn--compact"
          onClick={onNextSpread}
          aria-label="Next spread"
        >
          <IconChevronRight size={14} />
        </button>

        <span className="codex-status-strip__divider" />

        <button
          type="button"
          className={`editorial-btn editorial-btn--compact ${tiltEnabled ? 'is-active' : ''}`}
          onClick={onToggleTilt}
          title="Toggle subtle 3D camera parallax"
        >
          3D Parallax
        </button>

        <button
          type="button"
          className="editorial-btn editorial-btn--compact"
          onClick={onSwitchToScroll}
          title="Switch to Scroll mode for word highlighting and notes"
        >
          <IconScroll size={14} />
          <span>Annotate</span>
        </button>
      </div>
    </div>
  );
}
