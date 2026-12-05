import { useEffect, useRef } from 'react';
import { IconChevronLeft, IconChevronRight, IconScroll } from './Icons';

interface CodexOverlayProps {
  bookName: string;
  bookShortName: string;
  chapterNumber: number;
  positionLabel: string;
  verseRangeLabel: string;
  tiltEnabled: boolean;
  codexZoom: number;
  onPrevSpread: () => void;
  onNextSpread: () => void;
  onToggleTilt: () => void;
  onChangeZoom: (nextZoom: number) => void;
  onPanDelta: (dx: number, dy: number) => void;
  onSwitchToScroll: () => void;
}

function touchDist(a: Touch, b: Touch): number {
  return Math.hypot(a.clientX - b.clientX, a.clientY - b.clientY);
}

export function CodexOverlay({
  bookShortName,
  chapterNumber,
  positionLabel,
  verseRangeLabel,
  tiltEnabled,
  codexZoom,
  onPrevSpread,
  onNextSpread,
  onToggleTilt,
  onChangeZoom,
  onPanDelta,
  onSwitchToScroll,
}: CodexOverlayProps) {
  const surfaceRef = useRef<HTMLDivElement | null>(null);
  const wheelCooldownRef = useRef(0);
  const lastTapRef = useRef(0);
  const pinchStartDistRef = useRef<number | null>(null);
  const pinchStartZoomRef = useRef(1.0);
  const dragStartRef = useRef<{ x: number; y: number; moved: boolean } | null>(null);
  const zoomRef = useRef(codexZoom);
  zoomRef.current = codexZoom;

  // Non-passive wheel & touch listeners so pinch/ctrl+wheel cleanly zooms the 3D Codex instead of browser chrome
  useEffect(() => {
    const el = surfaceRef.current;
    if (!el) return;

    const onWheel = (e: WheelEvent) => {
      if (e.ctrlKey || e.metaKey) {
        // Trackpad pinch or Ctrl+Wheel -> smooth 3D Codex zoom
        e.preventDefault();
        const factor = Math.exp(-e.deltaY * 0.004);
        onChangeZoom(Math.max(0.85, Math.min(1.85, zoomRef.current * factor)));
        return;
      }

      if (zoomRef.current > 1.04) {
        // When zoomed in, two-finger scroll pans smoothly around the page
        e.preventDefault();
        onPanDelta(e.deltaX * 0.0035, -e.deltaY * 0.0035);
        return;
      }

      // Unzoomed wheel turns pages with gentle debounce
      const mag = Math.abs(e.deltaX) > Math.abs(e.deltaY) ? e.deltaX : e.deltaY;
      if (Math.abs(mag) < 18) return;
      const now = performance.now();
      if (now - wheelCooldownRef.current < 380) return;
      wheelCooldownRef.current = now;
      if (mag > 0) onNextSpread();
      else onPrevSpread();
    };

    const onTouchStart = (e: TouchEvent) => {
      if (e.touches.length === 2) {
        pinchStartDistRef.current = touchDist(e.touches[0], e.touches[1]);
        pinchStartZoomRef.current = zoomRef.current;
        dragStartRef.current = null;
      } else if (e.touches.length === 1) {
        pinchStartDistRef.current = null;
        dragStartRef.current = {
          x: e.touches[0].clientX,
          y: e.touches[0].clientY,
          moved: false,
        };
      }
    };

    const onTouchMove = (e: TouchEvent) => {
      if (e.touches.length === 2 && pinchStartDistRef.current != null) {
        e.preventDefault();
        const dist = touchDist(e.touches[0], e.touches[1]);
        const ratio = dist / Math.max(10, pinchStartDistRef.current);
        onChangeZoom(Math.max(0.85, Math.min(1.85, pinchStartZoomRef.current * ratio)));
      } else if (e.touches.length === 1 && dragStartRef.current) {
        const dx = e.touches[0].clientX - dragStartRef.current.x;
        const dy = e.touches[0].clientY - dragStartRef.current.y;
        if (Math.hypot(dx, dy) > 8) dragStartRef.current.moved = true;

        if (zoomRef.current > 1.04) {
          e.preventDefault();
          onPanDelta(-dx * 0.0055, dy * 0.0055);
          dragStartRef.current.x = e.touches[0].clientX;
          dragStartRef.current.y = e.touches[0].clientY;
        }
      }
    };

    const onTouchEnd = (e: TouchEvent) => {
      if (e.touches.length < 2) {
        pinchStartDistRef.current = null;
      }
      if (e.touches.length === 0 && dragStartRef.current) {
        const start = dragStartRef.current;
        dragStartRef.current = null;
        const changed = e.changedTouches[0];
        if (!changed) return;
        const dx = changed.clientX - start.x;
        const dy = changed.clientY - start.y;

        // Horizontal swipe turns page when unzoomed
        if (zoomRef.current <= 1.04 && Math.abs(dx) > 42 && Math.abs(dx) > Math.abs(dy) * 1.3) {
          if (dx < 0) onNextSpread();
          else onPrevSpread();
          return;
        }

        // Double-tap toggles 3D zoom (1.0x <-> 1.45x)
        if (!start.moved) {
          const now = performance.now();
          if (now - lastTapRef.current < 300) {
            lastTapRef.current = 0;
            onChangeZoom(zoomRef.current > 1.15 ? 1.0 : 1.45);
          } else {
            lastTapRef.current = now;
          }
        }
      }
    };

    el.addEventListener('wheel', onWheel, { passive: false });
    el.addEventListener('touchstart', onTouchStart, { passive: true });
    el.addEventListener('touchmove', onTouchMove, { passive: false });
    el.addEventListener('touchend', onTouchEnd, { passive: true });
    return () => {
      el.removeEventListener('wheel', onWheel);
      el.removeEventListener('touchstart', onTouchStart);
      el.removeEventListener('touchmove', onTouchMove);
      el.removeEventListener('touchend', onTouchEnd);
    };
  }, [onChangeZoom, onPanDelta, onNextSpread, onPrevSpread]);

  // Desktop mouse drag-to-pan when zoomed in, plus double-click zoom toggle
  const mouseDragRef = useRef<{ x: number; y: number } | null>(null);

  const zoomPct = Math.round(codexZoom * 100);

  return (
    <div className="codex-overlay" aria-label="3D Codex controls">
      {/* Full-canvas interactive gesture surface for swipe, pinch-to-zoom, wheel, and pan */}
      <div
        ref={surfaceRef}
        className={`codex-gesture-surface ${codexZoom > 1.04 ? 'is-zoomed' : ''}`}
        onDoubleClick={() => onChangeZoom(codexZoom > 1.15 ? 1.0 : 1.45)}
        onMouseDown={(e) => {
          if (codexZoom > 1.04 && e.button === 0) {
            mouseDragRef.current = { x: e.clientX, y: e.clientY };
          }
        }}
        onMouseMove={(e) => {
          if (!mouseDragRef.current) return;
          const dx = e.clientX - mouseDragRef.current.x;
          const dy = e.clientY - mouseDragRef.current.y;
          mouseDragRef.current = { x: e.clientX, y: e.clientY };
          onPanDelta(-dx * 0.0045, dy * 0.0045);
        }}
        onMouseUp={() => {
          mouseDragRef.current = null;
        }}
        onMouseLeave={() => {
          mouseDragRef.current = null;
        }}
      />

      {/* Left/Right edge click zones for natural page turning */}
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
          {positionLabel}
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

        <div className="segmented-group codex-zoom-group" role="group" aria-label="Zoom">
          <button
            type="button"
            className="editorial-btn editorial-btn--compact"
            aria-label="Zoom out"
            title="Zoom out (-)"
            onClick={() => onChangeZoom(Math.max(0.85, Number((codexZoom - 0.15).toFixed(2))))}
          >
            −
          </button>
          <button
            type="button"
            className="editorial-btn editorial-btn--compact"
            aria-label="Reset zoom"
            title="Reset zoom (0)"
            onClick={() => onChangeZoom(1.0)}
          >
            {zoomPct}%
          </button>
          <button
            type="button"
            className="editorial-btn editorial-btn--compact"
            aria-label="Zoom in"
            title="Zoom in (+)"
            onClick={() => onChangeZoom(Math.min(1.85, Number((codexZoom + 0.15).toFixed(2))))}
          >
            +
          </button>
        </div>

        <button
          type="button"
          className={`editorial-btn editorial-btn--compact codex-parallax-btn ${tiltEnabled ? 'is-active' : ''}`}
          onClick={onToggleTilt}
          title="Toggle subtle 3D camera parallax"
        >
          3D Parallax
        </button>

        <button
          type="button"
          className="editorial-btn editorial-btn--compact"
          onClick={onSwitchToScroll}
          title="Switch to Scroll mode for word highlighting and notes (M)"
        >
          <IconScroll size={14} />
          <span>Annotate</span>
        </button>
      </div>
    </div>
  );
}
