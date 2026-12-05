import { useEffect, useRef } from 'react';
import type { BookEntity } from '../data/models';
import type { BsbPalette } from '../theme/palettes';
import {
  type CanonBookHover,
  CodexScene,
  type CodexSpreadTextures,
  type StageMode,
} from './CodexScene';

export interface ThreeStageHandle {
  triggerPageTurn: CodexScene['triggerPageTurn'];
  setScrollFactor: (factor: number) => void;
  panCodexBy: (dx: number, dy: number) => void;
  resetCodexPan: () => void;
}

interface ThreeStageProps {
  mode: StageMode;
  palette: BsbPalette;
  spreadTextures: CodexSpreadTextures | null;
  bookProgress: number;
  books: BookEntity[];
  currentBookId: number;
  visitedChaptersByBook: Record<number, number[]>;
  tiltEnabled: boolean;
  codexZoom?: number;
  ambientAtmosphere?: boolean;
  pageTurnAnimations?: boolean;
  portraitFocusSide?: 'left' | 'right';
  onCanonHover?: (hover: CanonBookHover | null) => void;
  onCanonSelect?: (book: BookEntity) => void;
  stageRef?: React.MutableRefObject<ThreeStageHandle | null>;
}

export function ThreeStage({
  mode,
  palette,
  spreadTextures,
  bookProgress,
  books,
  currentBookId,
  visitedChaptersByBook,
  tiltEnabled,
  codexZoom = 1.0,
  ambientAtmosphere = true,
  pageTurnAnimations = true,
  portraitFocusSide = 'left',
  onCanonHover,
  onCanonSelect,
  stageRef,
}: ThreeStageProps) {
  const containerRef = useRef<HTMLDivElement | null>(null);
  const sceneRef = useRef<CodexScene | null>(null);

  useEffect(() => {
    const el = containerRef.current;
    if (!el) return;
    const scene = new CodexScene(el, palette);
    sceneRef.current = scene;

    if (stageRef) {
      stageRef.current = {
        triggerPageTurn: scene.triggerPageTurn.bind(scene),
        setScrollFactor: scene.setScrollFactor.bind(scene),
        panCodexBy: scene.panCodexBy.bind(scene),
        resetCodexPan: scene.resetCodexPan.bind(scene),
      };
    }

    return () => {
      if (stageRef) stageRef.current = null;
      scene.dispose();
      sceneRef.current = null;
    };
    // Initialize WebGL context once
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  useEffect(() => {
    sceneRef.current?.applyPalette(palette);
  }, [palette]);

  useEffect(() => {
    sceneRef.current?.setMode(mode);
  }, [mode]);

  useEffect(() => {
    sceneRef.current?.setReadingTiltEnabled(tiltEnabled);
  }, [tiltEnabled]);

  useEffect(() => {
    sceneRef.current?.setPortraitFocusSide(portraitFocusSide);
  }, [portraitFocusSide]);

  useEffect(() => {
    sceneRef.current?.setCodexZoom(codexZoom);
  }, [codexZoom]);

  useEffect(() => {
    sceneRef.current?.setAmbientAtmosphere(ambientAtmosphere);
  }, [ambientAtmosphere]);

  useEffect(() => {
    sceneRef.current?.setPageTurnAnimations(pageTurnAnimations);
  }, [pageTurnAnimations]);

  useEffect(() => {
    if (spreadTextures) {
      sceneRef.current?.setSpreadTextures(spreadTextures);
    }
  }, [spreadTextures]);

  useEffect(() => {
    sceneRef.current?.setBookProgress(bookProgress);
  }, [bookProgress]);

  useEffect(() => {
    if (books.length > 0) {
      sceneRef.current?.buildCanonShelf(books, currentBookId, visitedChaptersByBook);
    }
  }, [books, currentBookId, visitedChaptersByBook, palette]);

  useEffect(() => {
    sceneRef.current?.setCanonCallbacks(onCanonHover ?? null, onCanonSelect ?? null);
  }, [onCanonHover, onCanonSelect]);

  return (
    <div
      ref={containerRef}
      className={`three-stage three-stage--${mode.toLowerCase()}`}
      aria-hidden={mode === 'SCROLL'}
    />
  );
}
