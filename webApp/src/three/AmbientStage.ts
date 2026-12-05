import * as THREE from 'three';
import type { BsbPalette } from '../theme/palettes';

const PAPER_VERTEX_SHADER = /* glsl */ `
  varying vec2 vUv;
  void main() {
    vUv = uv;
    gl_Position = projectionMatrix * modelViewMatrix * vec4(position, 1.0);
  }
`;

const PAPER_FRAGMENT_SHADER = /* glsl */ `
  uniform vec3 uBaseColor;
  uniform vec3 uAccentColor;
  uniform vec2 uLightPos;
  uniform float uTime;
  uniform float uDark;
  uniform float uScroll;
  uniform float uAtmosphere;
  varying vec2 vUv;

  float hash(vec2 p) {
    return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453123);
  }

  float noise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    float a = hash(i);
    float b = hash(i + vec2(1.0, 0.0));
    float c = hash(i + vec2(0.0, 1.0));
    float d = hash(i + vec2(1.0, 1.0));
    return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
  }

  void main() {
    vec2 uv = vUv;
    vec3 col = uBaseColor;

    if (uAtmosphere > 0.5) {
      float fiber = noise(uv * vec2(180.0, 95.0) + vec2(0.0, uScroll * 2.0));
      float fine = noise(uv * 520.0);
      float grain = (fiber * 0.65 + fine * 0.35 - 0.5) * (uDark > 0.5 ? 0.018 : 0.024);

      float dist = distance(uv, uLightPos);
      float lamp = exp(-dist * dist * 1.65);
      vec3 warmGlow = mix(vec3(1.0, 0.95, 0.86), uAccentColor, 0.16);

      col += vec3(grain);
      col += warmGlow * lamp * (uDark > 0.5 ? 0.065 : 0.048);

      float vig = smoothstep(1.22, 0.25, distance(uv, vec2(0.5)));
      col *= mix(0.92, 1.0, vig);
    }

    gl_FragColor = vec4(col, 1.0);
    #include <colorspace_fragment>
  }
`;

const SWEEP_VERTEX_SHADER = /* glsl */ `
  varying vec2 vUv;
  varying float vDepth;
  void main() {
    vUv = uv;
    vec4 mvPos = modelViewMatrix * vec4(position, 1.0);
    vDepth = -mvPos.z;
    gl_Position = projectionMatrix * mvPos;
  }
`;

const SWEEP_FRAGMENT_SHADER = /* glsl */ `
  uniform vec3 uPaperColor;
  uniform vec3 uGoldColor;
  uniform vec3 uAccentColor;
  uniform float uEnvelope;
  uniform float uDir;
  uniform float uDark;
  varying vec2 vUv;
  varying float vDepth;

  void main() {
    float u = vUv.x;
    float v = vUv.y;

    // Soft feathered 3D light-wave envelope with zero hard rectangular borders
    float horiz = pow(sin(u * 3.14159265), 1.8);
    float vert = smoothstep(0.0, 0.16, v) * smoothstep(1.0, 0.84, v);

    // Specular highlight ridge on leading fold + warm shadow trail
    float crestPos = 0.5 + 0.14 * uDir;
    float crest = exp(-pow((u - crestPos) * 5.2, 2.0));
    float shadowSide = exp(-pow((u - (0.5 - 0.18 * uDir)) * 4.5, 2.0));

    vec3 highlightCol = mix(uPaperColor, uGoldColor, uDark > 0.5 ? 0.52 : 0.36);
    vec3 shadowCol = mix(uAccentColor * 0.35, vec3(0.04, 0.03, 0.02), uDark > 0.5 ? 0.45 : 0.72);
    vec3 col = mix(highlightCol, shadowCol, shadowSide * 0.42);
    col += uGoldColor * crest * (uDark > 0.5 ? 0.35 : 0.22);

    float depthBoost = clamp(1.15 - (vDepth - 4.0) * 0.06, 0.75, 1.2);
    float alpha = horiz * vert * uEnvelope * depthBoost * (uDark > 0.5 ? 0.30 : 0.26);

    gl_FragColor = vec4(col, alpha);
    #include <colorspace_fragment>
  }
`;

const RIPPLE_FRAGMENT_SHADER = /* glsl */ `
  uniform float uProgress;
  uniform vec3 uGoldColor;
  uniform vec3 uAccentColor;
  uniform float uDark;
  uniform float uAspect;
  varying vec2 vUv;

  void main() {
    if (uProgress <= 0.0 || uProgress >= 1.0) {
      discard;
    }

    vec2 centered = (vUv - 0.5) * vec2(uAspect, 1.0);
    float r = length(centered);

    float ring1 = exp(-pow((r - uProgress * 0.95) * 9.5, 2.0));
    float p2 = max(0.0, uProgress - 0.14);
    float ring2 = p2 > 0.0 ? exp(-pow((r - p2 * 0.85) * 12.0, 2.0)) * 0.5 : 0.0;

    float fade = sin(uProgress * 3.14159265) * (1.0 - uProgress * 0.25);
    vec3 col = mix(uGoldColor, uAccentColor, 0.38);
    float alpha = (ring1 + ring2) * fade * (uDark > 0.5 ? 0.34 : 0.28);

    gl_FragColor = vec4(col, alpha);
    #include <colorspace_fragment>
  }
`;

function createSoftMoteTexture(): THREE.CanvasTexture {
  const size = 64;
  const canvas = document.createElement('canvas');
  canvas.width = size;
  canvas.height = size;
  const ctx = canvas.getContext('2d');
  if (ctx) {
    const half = size / 2;
    const grad = ctx.createRadialGradient(half, half, 0, half, half, half);
    grad.addColorStop(0.0, 'rgba(255, 255, 255, 1.0)');
    grad.addColorStop(0.32, 'rgba(255, 255, 255, 0.55)');
    grad.addColorStop(0.7, 'rgba(255, 255, 255, 0.14)');
    grad.addColorStop(1.0, 'rgba(255, 255, 255, 0.0)');
    ctx.fillStyle = grad;
    ctx.fillRect(0, 0, size, size);
  }
  const tex = new THREE.CanvasTexture(canvas);
  tex.needsUpdate = true;
  return tex;
}

export interface AmbientStageOptions {
  atmosphereEnabled?: boolean;
  animationsEnabled?: boolean;
  parallaxEnabled?: boolean;
}

export class AmbientStage {
  private bgContainer: HTMLElement;
  private fxContainer: HTMLElement;

  private renderer: THREE.WebGLRenderer | null = null;
  private fxRenderer: THREE.WebGLRenderer | null = null;

  private scene: THREE.Scene;
  private fxScene: THREE.Scene;
  private camera: THREE.PerspectiveCamera;
  private fxCamera: THREE.PerspectiveCamera;

  private rafId = 0;
  private disposed = false;
  private reducedMotionQuery: MediaQueryList;
  private reducedMotion: boolean;

  private palette: BsbPalette;
  private atmosphereEnabled: boolean;
  private animationsEnabled: boolean;
  private parallaxEnabled: boolean;

  private moteTexture: THREE.CanvasTexture;
  private backdropGeom: THREE.PlaneGeometry;
  private backdropMat: THREE.ShaderMaterial;
  private motesGeom: THREE.BufferGeometry;
  private motesPoints: THREE.Points;
  private motesMat: THREE.PointsMaterial;

  // Foreground FX layer (visible above reading sheet without occluding text)
  private fxMotesGeom: THREE.BufferGeometry;
  private fxMotesPoints: THREE.Points;
  private fxMotesMat: THREE.PointsMaterial;

  private sweepGeom: THREE.PlaneGeometry;
  private sweepBasePos: Float32Array;
  private sweepMat: THREE.ShaderMaterial;
  private sweepMesh: THREE.Mesh;
  private sweepActive = false;
  private sweepDir: 1 | -1 = 1;
  private sweepProgress = 0;

  private rippleGeom: THREE.PlaneGeometry;
  private rippleMat: THREE.ShaderMaterial;
  private rippleMesh: THREE.Mesh;
  private rippleActive = false;
  private rippleProgress = 0;

  // Directional 3D breeze impulse on page/chapter turns
  private breezeVelX = 0;
  private breezeOffsetX = 0;

  private pointer = new THREE.Vector2(0, 0);
  private smoothPointer = new THREE.Vector2(0, 0);
  private scrollFactor = 0;
  private fxCleared = true;

  constructor(
    bgContainer: HTMLElement,
    fxContainer: HTMLElement,
    initialPalette: BsbPalette,
    options: AmbientStageOptions = {},
  ) {
    this.bgContainer = bgContainer;
    this.fxContainer = fxContainer;
    this.palette = initialPalette;
    this.atmosphereEnabled = options.atmosphereEnabled ?? true;
    this.animationsEnabled = options.animationsEnabled ?? true;
    this.parallaxEnabled = options.parallaxEnabled ?? true;

    this.reducedMotionQuery = window.matchMedia('(prefers-reduced-motion: reduce)');
    this.reducedMotion = this.reducedMotionQuery.matches;

    const w = Math.max(1, bgContainer.clientWidth || window.innerWidth);
    const h = Math.max(1, bgContainer.clientHeight || window.innerHeight);

    this.scene = new THREE.Scene();
    this.scene.background = new THREE.Color(initialPalette.desk);
    this.fxScene = new THREE.Scene();

    this.camera = new THREE.PerspectiveCamera(40, w / h, 0.1, 40);
    this.camera.position.set(0, 0, 5.5);

    this.fxCamera = new THREE.PerspectiveCamera(40, w / h, 0.1, 40);
    this.fxCamera.position.set(0, 0, 5.5);

    try {
      this.renderer = new THREE.WebGLRenderer({
        antialias: true,
        alpha: false,
        powerPreference: 'high-performance',
      });
      this.renderer.setPixelRatio(Math.min(window.devicePixelRatio, 2));
      this.renderer.setSize(w, h);
      this.renderer.toneMapping = THREE.NoToneMapping;
      bgContainer.appendChild(this.renderer.domElement);
    } catch {
      this.renderer = null;
    }

    try {
      this.fxRenderer = new THREE.WebGLRenderer({
        antialias: true,
        alpha: true,
        powerPreference: 'high-performance',
      });
      this.fxRenderer.setPixelRatio(Math.min(window.devicePixelRatio, 2));
      this.fxRenderer.setSize(w, h);
      this.fxRenderer.toneMapping = THREE.NoToneMapping;
      this.fxRenderer.setClearColor(0x000000, 0);
      fxContainer.appendChild(this.fxRenderer.domElement);
    } catch {
      this.fxRenderer = null;
    }

    this.moteTexture = createSoftMoteTexture();

    // Full-viewport rag-paper & warm lamp-light shader backdrop
    this.backdropMat = new THREE.ShaderMaterial({
      vertexShader: PAPER_VERTEX_SHADER,
      fragmentShader: PAPER_FRAGMENT_SHADER,
      uniforms: {
        uBaseColor: { value: new THREE.Color(initialPalette.desk) },
        uAccentColor: { value: new THREE.Color(initialPalette.accent) },
        uLightPos: { value: new THREE.Vector2(0.55, 0.6) },
        uTime: { value: 0 },
        uDark: { value: initialPalette.isDark ? 1 : 0 },
        uScroll: { value: 0 },
        uAtmosphere: { value: this.atmosphereEnabled ? 1 : 0 },
      },
      depthWrite: false,
    });
    this.backdropGeom = new THREE.PlaneGeometry(26, 16);
    const backdrop = new THREE.Mesh(this.backdropGeom, this.backdropMat);
    backdrop.position.set(0, 0, -3.5);
    this.scene.add(backdrop);

    // Background 3D depth-layered dust motes
    const bgMoteCount = 64;
    const bgPos = new Float32Array(bgMoteCount * 3);
    for (let i = 0; i < bgMoteCount; i++) {
      bgPos[i * 3] = (Math.random() - 0.5) * 11.5;
      bgPos[i * 3 + 1] = (Math.random() - 0.5) * 6.5;
      bgPos[i * 3 + 2] = -1.8 + Math.random() * 3.4;
    }
    this.motesGeom = new THREE.BufferGeometry();
    this.motesGeom.setAttribute('position', new THREE.BufferAttribute(bgPos, 3));
    this.motesMat = new THREE.PointsMaterial({
      color: initialPalette.goldLeaf,
      map: this.moteTexture,
      size: 0.11,
      transparent: true,
      opacity: 0.34,
      depthWrite: false,
      blending: THREE.NormalBlending,
    });
    this.motesPoints = new THREE.Points(this.motesGeom, this.motesMat);
    this.scene.add(this.motesPoints);

    // Peripheral foreground 3D motes (visible around sheet edges & swept by page-turn breeze)
    const fgMoteCount = 28;
    const fgPos = new Float32Array(fgMoteCount * 3);
    for (let i = 0; i < fgMoteCount; i++) {
      const side = i % 2 === 0 ? -1 : 1;
      fgPos[i * 3] = side * (2.5 + Math.random() * 2.6);
      fgPos[i * 3 + 1] = (Math.random() - 0.5) * 5.2;
      fgPos[i * 3 + 2] = 0.6 + Math.random() * 2.0;
    }
    this.fxMotesGeom = new THREE.BufferGeometry();
    this.fxMotesGeom.setAttribute('position', new THREE.BufferAttribute(fgPos, 3));
    this.fxMotesMat = new THREE.PointsMaterial({
      color: initialPalette.goldLeaf,
      map: this.moteTexture,
      size: 0.085,
      transparent: true,
      opacity: 0.32,
      depthWrite: false,
    });
    this.fxMotesPoints = new THREE.Points(this.fxMotesGeom, this.fxMotesMat);
    this.fxScene.add(this.fxMotesPoints);

    // 3D curved light-wave ribbon for page & chapter turns (feathered alpha, zero hard rectangles)
    this.sweepGeom = new THREE.PlaneGeometry(3.4, 7.2, 28, 12);
    this.sweepBasePos = new Float32Array(this.sweepGeom.attributes.position.array);
    this.sweepMat = new THREE.ShaderMaterial({
      vertexShader: SWEEP_VERTEX_SHADER,
      fragmentShader: SWEEP_FRAGMENT_SHADER,
      uniforms: {
        uPaperColor: { value: new THREE.Color(initialPalette.paper) },
        uGoldColor: { value: new THREE.Color(initialPalette.goldLeaf) },
        uAccentColor: { value: new THREE.Color(initialPalette.accent) },
        uEnvelope: { value: 0 },
        uDir: { value: 1 },
        uDark: { value: initialPalette.isDark ? 1 : 0 },
      },
      transparent: true,
      depthWrite: false,
      side: THREE.DoubleSide,
    });
    this.sweepMesh = new THREE.Mesh(this.sweepGeom, this.sweepMat);
    this.sweepMesh.visible = false;
    this.fxScene.add(this.sweepMesh);

    // 3D radial luminous ripple for book / chapter jumps
    this.rippleGeom = new THREE.PlaneGeometry(18, 11);
    this.rippleMat = new THREE.ShaderMaterial({
      vertexShader: PAPER_VERTEX_SHADER,
      fragmentShader: RIPPLE_FRAGMENT_SHADER,
      uniforms: {
        uProgress: { value: 0 },
        uGoldColor: { value: new THREE.Color(initialPalette.goldLeaf) },
        uAccentColor: { value: new THREE.Color(initialPalette.accent) },
        uDark: { value: initialPalette.isDark ? 1 : 0 },
        uAspect: { value: w / h },
      },
      transparent: true,
      depthWrite: false,
    });
    this.rippleMesh = new THREE.Mesh(this.rippleGeom, this.rippleMat);
    this.rippleMesh.position.set(0, 0, 0.2);
    this.rippleMesh.visible = false;
    this.fxScene.add(this.rippleMesh);

    this.applyPalette(initialPalette);
    window.addEventListener('resize', this.handleResize);
    window.addEventListener('pointermove', this.handlePointerMove);
    this.reducedMotionQuery.addEventListener('change', this.handleReducedMotionChange);

    this.animate();
  }

  public applyPalette(palette: BsbPalette): void {
    this.palette = palette;
    this.scene.background = new THREE.Color(palette.desk);

    this.backdropMat.uniforms.uBaseColor.value.set(palette.desk);
    this.backdropMat.uniforms.uAccentColor.value.set(palette.accent);
    this.backdropMat.uniforms.uDark.value = palette.isDark ? 1 : 0;

    this.sweepMat.uniforms.uPaperColor.value.set(palette.paper);
    this.sweepMat.uniforms.uGoldColor.value.set(palette.goldLeaf);
    this.sweepMat.uniforms.uAccentColor.value.set(palette.accent);
    this.sweepMat.uniforms.uDark.value = palette.isDark ? 1 : 0;

    this.rippleMat.uniforms.uGoldColor.value.set(palette.goldLeaf);
    this.rippleMat.uniforms.uAccentColor.value.set(palette.accent);
    this.rippleMat.uniforms.uDark.value = palette.isDark ? 1 : 0;

    this.motesMat.color.set(palette.goldLeaf);
    this.fxMotesMat.color.set(palette.goldLeaf);
    this.syncAtmosphereVisibility();
  }

  public setAtmosphereEnabled(enabled: boolean): void {
    this.atmosphereEnabled = enabled;
    this.backdropMat.uniforms.uAtmosphere.value = enabled ? 1 : 0;
    this.syncAtmosphereVisibility();
  }

  public setAnimationsEnabled(enabled: boolean): void {
    this.animationsEnabled = enabled;
    if (!enabled) {
      this.breezeVelX = 0;
      this.sweepActive = false;
      this.sweepMesh.visible = false;
      this.rippleActive = false;
      this.rippleMesh.visible = false;
      this.rippleMat.uniforms.uProgress.value = 0;
    }
  }

  public setParallaxEnabled(enabled: boolean): void {
    this.parallaxEnabled = enabled;
  }

  public setScrollFactor(factor: number): void {
    this.scrollFactor = factor;
    this.backdropMat.uniforms.uScroll.value = factor;
  }

  public triggerPageSweep(direction: 1 | -1): void {
    if (this.reducedMotion || !this.animationsEnabled) return;
    this.breezeVelX = -direction * 0.055;
    this.sweepDir = direction;
    this.sweepProgress = 0;
    this.sweepActive = true;
    this.sweepMesh.visible = true;
    this.sweepMat.uniforms.uDir.value = direction;
    this.updateSweepMesh(0.001);
  }

  public triggerBookRipple(): void {
    if (this.reducedMotion || !this.animationsEnabled) return;
    this.rippleProgress = 0.001;
    this.rippleActive = true;
    this.rippleMesh.visible = true;
    this.rippleMat.uniforms.uProgress.value = this.rippleProgress;
  }

  private syncAtmosphereVisibility(): void {
    const showMotes =
      this.atmosphereEnabled && !this.reducedMotion && this.palette.theme !== 'AMOLED_DARK';
    this.motesPoints.visible = showMotes;
    this.motesMat.opacity = showMotes ? (this.palette.isDark ? 0.30 : 0.36) : 0;

    this.fxMotesPoints.visible = showMotes;
    this.fxMotesMat.opacity = showMotes ? (this.palette.isDark ? 0.28 : 0.32) : 0;
  }

  private updateSweepMesh(p: number): void {
    // Ease-out cubic 3D wave sweeping right->left (dir=1) or left->right (dir=-1)
    const eased = 1 - Math.pow(1 - p, 3);
    const travel = (1 - eased * 2) * 4.6 * this.sweepDir;
    const envelope = Math.sin(p * Math.PI);

    const pos = this.sweepMesh.geometry.attributes.position;
    for (let i = 0; i < pos.count; i++) {
      const bx = this.sweepBasePos[i * 3];
      const by = this.sweepBasePos[i * 3 + 1];
      const u = (bx + 1.7) / 3.4;
      const waveZ = Math.sin(u * Math.PI) * 0.85 * envelope;
      const twistX = bx * (0.78 + 0.24 * envelope);
      const bendY = by + Math.sin(u * Math.PI) * 0.1 * envelope;
      pos.setXYZ(i, twistX, bendY, waveZ);
    }
    pos.needsUpdate = true;

    this.sweepMesh.position.set(travel, 0, 0.7);
    this.sweepMesh.rotation.y = -this.sweepDir * (0.42 - eased * 0.84);
    this.sweepMat.uniforms.uEnvelope.value = envelope;
  }

  private handleReducedMotionChange = (e: MediaQueryListEvent): void => {
    this.reducedMotion = e.matches;
    if (this.reducedMotion) {
      this.sweepActive = false;
      this.sweepMesh.visible = false;
      this.rippleActive = false;
      this.rippleMesh.visible = false;
      this.breezeVelX = 0;
      this.breezeOffsetX = 0;
    }
    this.syncAtmosphereVisibility();
  };

  private handleResize = (): void => {
    if (this.disposed) return;
    const w = Math.max(1, this.bgContainer.clientWidth || window.innerWidth);
    const h = Math.max(1, this.bgContainer.clientHeight || window.innerHeight);

    this.camera.aspect = w / h;
    this.camera.updateProjectionMatrix();
    this.renderer?.setSize(w, h);

    this.fxCamera.aspect = w / h;
    this.fxCamera.updateProjectionMatrix();
    this.fxRenderer?.setSize(w, h);

    this.rippleMat.uniforms.uAspect.value = w / h;
  };

  private handlePointerMove = (e: PointerEvent): void => {
    const w = Math.max(1, window.innerWidth);
    const h = Math.max(1, window.innerHeight);
    const nx = (e.clientX / w) * 2 - 1;
    const ny = -(e.clientY / h) * 2 + 1;
    this.pointer.set(nx, ny);
    if (this.parallaxEnabled && !this.reducedMotion) {
      this.backdropMat.uniforms.uLightPos.value.set(0.5 + nx * 0.16, 0.55 + ny * 0.14);
    }
  };

  private animate = (): void => {
    if (this.disposed) return;
    this.rafId = requestAnimationFrame(this.animate);

    const t = performance.now() * 0.001;
    this.backdropMat.uniforms.uTime.value = t;

    const parallaxActive = this.parallaxEnabled && !this.reducedMotion;
    const targetX = parallaxActive ? this.pointer.x : 0;
    const targetY = parallaxActive ? this.pointer.y : 0;
    this.smoothPointer.x += (targetX - this.smoothPointer.x) * 0.08;
    this.smoothPointer.y += (targetY - this.smoothPointer.y) * 0.08;

    this.camera.position.x = this.smoothPointer.x * 0.24;
    this.camera.position.y = this.smoothPointer.y * 0.16 - this.scrollFactor * 0.12;
    this.camera.lookAt(0, 0, 0);

    this.fxCamera.position.x = this.smoothPointer.x * 0.28;
    this.fxCamera.position.y = this.smoothPointer.y * 0.18 - this.scrollFactor * 0.14;
    this.fxCamera.lookAt(0, 0, 0);

    if (this.motesPoints.visible) {
      this.breezeOffsetX += this.breezeVelX;
      this.breezeVelX *= 0.92;
      this.breezeOffsetX *= 0.96;

      this.motesPoints.rotation.y = Math.sin(t * 0.09) * 0.06 + this.smoothPointer.x * 0.04;
      this.motesPoints.position.x = this.breezeOffsetX * 0.7;
      this.motesPoints.position.y = Math.sin(t * 0.24) * 0.08 - this.scrollFactor * 0.16;

      this.fxMotesPoints.rotation.y = Math.sin(t * 0.11 + 1.2) * 0.07 + this.smoothPointer.x * 0.06;
      this.fxMotesPoints.position.x = this.breezeOffsetX * 1.3;
      this.fxMotesPoints.position.y = Math.cos(t * 0.28) * 0.09 - this.scrollFactor * 0.22;
    }

    if (this.sweepActive) {
      this.sweepProgress += 0.036;
      if (this.sweepProgress >= 1) {
        this.sweepActive = false;
        this.sweepMesh.visible = false;
        this.sweepMat.uniforms.uEnvelope.value = 0;
      } else {
        this.updateSweepMesh(this.sweepProgress);
      }
    }

    if (this.rippleActive) {
      this.rippleProgress += 0.024;
      if (this.rippleProgress >= 1) {
        this.rippleActive = false;
        this.rippleMesh.visible = false;
        this.rippleMat.uniforms.uProgress.value = 0;
      } else {
        this.rippleMat.uniforms.uProgress.value = this.rippleProgress;
      }
    }

    this.renderer?.render(this.scene, this.camera);

    if (this.fxRenderer) {
      const hasFx = this.fxMotesPoints.visible || this.sweepActive || this.rippleActive;
      if (hasFx) {
        this.fxRenderer.render(this.fxScene, this.fxCamera);
        this.fxCleared = false;
      } else if (!this.fxCleared) {
        this.fxRenderer.clear();
        this.fxCleared = true;
      }
    }
  };

  public dispose(): void {
    this.disposed = true;
    cancelAnimationFrame(this.rafId);
    window.removeEventListener('resize', this.handleResize);
    window.removeEventListener('pointermove', this.handlePointerMove);
    this.reducedMotionQuery.removeEventListener('change', this.handleReducedMotionChange);

    this.moteTexture.dispose();
    this.backdropGeom.dispose();
    this.backdropMat.dispose();
    this.motesGeom.dispose();
    this.motesMat.dispose();
    this.fxMotesGeom.dispose();
    this.fxMotesMat.dispose();
    this.sweepGeom.dispose();
    this.sweepMat.dispose();
    this.rippleGeom.dispose();
    this.rippleMat.dispose();

    if (this.renderer) {
      this.renderer.dispose();
      this.renderer.domElement.remove();
    }
    if (this.fxRenderer) {
      this.fxRenderer.dispose();
      this.fxRenderer.domElement.remove();
    }
    void this.fxContainer;
  }
}
