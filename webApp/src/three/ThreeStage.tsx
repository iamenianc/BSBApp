import { useEffect, useRef } from 'react';
import type { BsbPalette } from '../theme/palettes';
import { AmbientStage } from './AmbientStage';

export interface ThreeStageHandle {
  triggerPageSweep: (direction: 1 | -1) => void;
  triggerBookRipple: () => void;
  setScrollFactor: (factor: number) => void;
}

interface ThreeStageProps {
  palette: BsbPalette;
  atmosphereEnabled: boolean;
  animationsEnabled: boolean;
  parallaxEnabled: boolean;
  stageRef?: React.MutableRefObject<ThreeStageHandle | null>;
}

export function ThreeStage({
  palette,
  atmosphereEnabled,
  animationsEnabled,
  parallaxEnabled,
  stageRef,
}: ThreeStageProps) {
  const bgContainerRef = useRef<HTMLDivElement | null>(null);
  const fxContainerRef = useRef<HTMLDivElement | null>(null);
  const stageInstanceRef = useRef<AmbientStage | null>(null);

  useEffect(() => {
    const bgEl = bgContainerRef.current;
    const fxEl = fxContainerRef.current;
    if (!bgEl || !fxEl) return;

    const stage = new AmbientStage(bgEl, fxEl, palette, {
      atmosphereEnabled,
      animationsEnabled,
      parallaxEnabled,
    });
    stageInstanceRef.current = stage;

    if (stageRef) {
      stageRef.current = {
        triggerPageSweep: stage.triggerPageSweep.bind(stage),
        triggerBookRipple: stage.triggerBookRipple.bind(stage),
        setScrollFactor: stage.setScrollFactor.bind(stage),
      };
    }

    return () => {
      if (stageRef) stageRef.current = null;
      stage.dispose();
      stageInstanceRef.current = null;
    };
    // Initialize WebGL context once
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  useEffect(() => {
    stageInstanceRef.current?.applyPalette(palette);
  }, [palette]);

  useEffect(() => {
    stageInstanceRef.current?.setAtmosphereEnabled(atmosphereEnabled);
  }, [atmosphereEnabled]);

  useEffect(() => {
    stageInstanceRef.current?.setAnimationsEnabled(animationsEnabled);
  }, [animationsEnabled]);

  useEffect(() => {
    stageInstanceRef.current?.setParallaxEnabled(parallaxEnabled);
  }, [parallaxEnabled]);

  return (
    <>
      <div ref={bgContainerRef} className="three-stage" aria-hidden="true" />
      <div ref={fxContainerRef} className="three-stage-fx" aria-hidden="true" />
    </>
  );
}
