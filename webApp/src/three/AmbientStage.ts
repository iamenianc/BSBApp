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
  uniform float uRippleProgress;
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
      float fiber = noise(uv * vec2(180.0, 95.0) + vec2(0.0, uScroll * 2.2));
      float fine = noise(uv * 520.0);
      float grain = (fiber * 0.65 + fine * 0.35 - 0.5) * (uDark > 0.5 ? 0.022 : 0.028);

      float dist = distance(uv, uLightPos);
      float lamp = exp(-dist * dist * 1.75);
      vec3 warmGlow = mix(vec3(1.0, 0.96, 0.88), uAccentColor, 0.16);

      col += vec3(grain);
      col += warmGlow * lamp * (uDark > 0.5 ? 0.055 : 0.04);

      float vig = smoothstep(1.18, 0.28, distance(uv, vec2(0.5)));
      col *= mix(0.93, 1.0, vig);
    }

    // Subtle 3D-lit radial chapter/book jump ripple
    if (uRippleProgress > 0.0 && uRippleProgress < 1.0) {
      float r = distance(uv, vec2(0.5, 0.5));
      float ring = exp(-pow((r - uRippleProgress * 0.95) * 14.0, 2.0));
      float fade = (1.0 - uRippleProgress) * sin(uRippleProgress * 3.14159);
      col += mix(vec3(1.0, 0.95, 0.84), uAccentColor, 0.45) * ring * fade * 0.16;
    }

    gl_FragColor = vec4(col, 1.0);
  }
`;

export class AmbientStage {
  private container: HTMLElement;
  private renderer: THREE.WebGLRenderer;
  private scene: THREE.Scene;
  private camera: THREE.PerspectiveCamera;
  private rafId = 0;
  private disposed = false;
  private reducedMotion: boolean;

  private palette: BsbPalette;
  private atmosphereEnabled = true;
  private animationsEnabled = true;

  private backdropMat: THREE.ShaderMaterial;
  private motesPoints: THREE.Points;
  private motesMat: THREE.PointsMaterial;

  // 3D curling light-veil transition mesh (only visible during page/chapter turn animation!)
  private sweepMesh: THREE.Mesh;
  private sweepMat: THREE.MeshStandardMaterial;
  private sweepBasePos: Float32Array;
  private sweepActive = false;
  private sweepDir: 1 | -1 = 1;
  private sweepProgress = 0;

  // Radial light ripple on book/chapter jump
  private rippleActive = false;
  private rippleProgress = 0;

  private pointer = new THREE.Vector2(0, 0);
  private scrollFactor = 0;

  constructor(container: HTMLElement, initialPalette: BsbPalette) {
    this.container = container;
    this.palette = initialPalette;
    this.reducedMotion = window.matchMedia('(prefers-reduced-motion: reduce)').matches;

    this.scene = new THREE.Scene();
    this.scene.background = new THREE.Color(initialPalette.desk);

    const w = Math.max(1, container.clientWidth);
    const h = Math.max(1, container.clientHeight);
    this.camera = new THREE.PerspectiveCamera(40, w / h, 0.1, 40);
    this.camera.position.set(0, 0, 5.5);

    this.renderer = new THREE.WebGLRenderer({
      antialias: true,
      alpha: false,
      powerPreference: 'high-performance',
    });
    this.renderer.setPixelRatio(Math.min(window.devicePixelRatio, 2));
    this.renderer.setSize(w, h);
    this.renderer.toneMapping = THREE.ACESFilmicToneMapping;
    container.appendChild(this.renderer.domElement);

    // Subtle studio lights for the 3D transition veil
    const hemi = new THREE.HemisphereLight('#fff9ef', '#4a3d31', 1.1);
    const key = new THREE.DirectionalLight('#fff5e6', 1.3);
    key.position.set(2.2, 3.2, 5.0);
    this.scene.add(hemi, key);

    // Full-viewport rag-paper & light-field shader backdrop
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
        uAtmosphere: { value: 1 },
        uRippleProgress: { value: 0 },
      },
      depthWrite: false,
    });
    const backdrop = new THREE.Mesh(new THREE.PlaneGeometry(24, 15), this.backdropMat);
    backdrop.position.set(0, 0, -3.5);
    this.scene.add(backdrop);

    // Serene floating gilded dust motes
    const moteCount = 46;
    const motePos = new Float32Array(moteCount * 3);
    for (let i = 0; i < moteCount; i++) {
      motePos[i * 3] = (Math.random() - 0.5) * 9.5;
      motePos[i * 3 + 1] = (Math.random() - 0.5) * 5.8;
      motePos[i * 3 + 2] = -1.5 + Math.random() * 3.2;
    }
    const moteGeom = new THREE.BufferGeometry();
    moteGeom.setAttribute('position', new THREE.BufferAttribute(motePos, 3));
    this.motesMat = new THREE.PointsMaterial({
      color: initialPalette.goldLeaf,
      size: 0.028,
      transparent: true,
      opacity: 0.2,
      depthWrite: false,
    });
    this.motesPoints = new THREE.Points(moteGeom, this.motesMat);
    this.scene.add(this.motesPoints);

    // 3D curling translucent transition ribbon/veil (purely an animation, never a 3D page)
    const sweepGeom = new THREE.PlaneGeometry(2.6, 5.2, 24, 10);
    this.sweepBasePos = new Float32Array(sweepGeom.attributes.position.array);
    this.sweepMat = new THREE.MeshStandardMaterial({
      color: initialPalette.paper,
      emissive: initialPalette.goldLeaf,
      emissiveIntensity: 0.12,
      roughness: 0.55,
      metalness: 0.08,
      transparent: true,
      opacity: 0,
      side: THREE.DoubleSide,
      depthWrite: false,
    });
    this.sweepMesh = new THREE.Mesh(sweepGeom, this.sweepMat);
    this.sweepMesh.visible = false;
    this.scene.add(this.sweepMesh);

    this.applyPalette(initialPalette);
    window.addEventListener('resize', this.handleResize);
    window.addEventListener('pointermove', this.handlePointerMove);

    this.animate();
  }

  public applyPalette(palette: BsbPalette): void {
    this.palette = palette;
    this.scene.background = new THREE.Color(palette.desk);
    this.backdropMat.uniforms.uBaseColor.value.set(palette.desk);
    this.backdropMat.uniforms.uAccentColor.value.set(palette.accent);
    this.backdropMat.uniforms.uDark.value = palette.isDark ? 1 : 0;

    this.sweepMat.color.set(palette.paper);
    this.sweepMat.emissive.set(palette.goldLeaf);

    this.motesMat.color.set(palette.goldLeaf);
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
      this.sweepActive = false;
      this.sweepMesh.visible = false;
      this.rippleActive = false;
      this.backdropMat.uniforms.uRippleProgress.value = 0;
    }
  }

  public setScrollFactor(factor: number): void {
    this.scrollFactor = factor;
    this.backdropMat.uniforms.uScroll.value = factor;
  }

  public triggerPageSweep(direction: 1 | -1): void {
    if (this.reducedMotion || !this.animationsEnabled) return;
    this.sweepDir = direction;
    this.sweepProgress = 0;
    this.sweepActive = true;
    this.sweepMesh.visible = true;
  }

  public triggerBookRipple(): void {
    if (this.reducedMotion || !this.animationsEnabled) return;
    this.rippleProgress = 0.001;
    this.rippleActive = true;
  }

  private syncAtmosphereVisibility(): void {
    const showMotes =
      this.atmosphereEnabled && !this.reducedMotion && this.palette.theme !== 'AMOLED_DARK';
    this.motesPoints.visible = showMotes;
    this.motesMat.opacity = showMotes ? (this.palette.isDark ? 0.16 : 0.2) : 0;
  }

  private updateSweepMesh(p: number): void {
    // Smooth ease-out-cubic sweep from right->left (dir=1) or left->right (dir=-1)
    const eased = 1 - Math.pow(1 - p, 3);
    const travel = (1 - eased * 2) * 4.4 * this.sweepDir;
    const envelope = Math.sin(p * Math.PI);

    const pos = this.sweepMesh.geometry.attributes.position;
    for (let i = 0; i < pos.count; i++) {
      const bx = this.sweepBasePos[i * 3];
      const by = this.sweepBasePos[i * 3 + 1];
      const u = (bx + 1.3) / 2.6; // 0..1 across veil width
      const waveZ = Math.sin(u * Math.PI) * 0.65 * envelope;
      const twistX = bx * (0.75 + 0.25 * envelope);
      const bendY = by + Math.sin(u * Math.PI) * 0.08 * envelope;
      pos.setXYZ(i, twistX, bendY, waveZ);
    }
    pos.needsUpdate = true;
    this.sweepMesh.geometry.computeVertexNormals();

    this.sweepMesh.position.set(travel, 0, 0.8);
    this.sweepMesh.rotation.y = -this.sweepDir * (0.35 - eased * 0.7);
    this.sweepMat.opacity = envelope * (this.palette.isDark ? 0.22 : 0.32);
  }

  private handleResize = (): void => {
    if (this.disposed) return;
    const w = Math.max(1, this.container.clientWidth);
    const h = Math.max(1, this.container.clientHeight);
    this.camera.aspect = w / h;
    this.camera.updateProjectionMatrix();
    this.renderer.setSize(w, h);
  };

  private handlePointerMove = (e: PointerEvent): void => {
    const rect = this.renderer.domElement.getBoundingClientRect();
    const nx = ((e.clientX - rect.left) / Math.max(1, rect.width)) * 2 - 1;
    const ny = -((e.clientY - rect.top) / Math.max(1, rect.height)) * 2 + 1;
    this.pointer.set(nx, ny);
    this.backdropMat.uniforms.uLightPos.value.set(0.5 + nx * 0.16, 0.55 + ny * 0.14);
  };

  private animate = (): void => {
    if (this.disposed) return;
    this.rafId = requestAnimationFrame(this.animate);

    const t = performance.now() * 0.001;
    this.backdropMat.uniforms.uTime.value = t;

    if (this.motesPoints.visible) {
      this.motesPoints.rotation.y = Math.sin(t * 0.08) * 0.06 + this.pointer.x * 0.04;
      this.motesPoints.position.y = Math.sin(t * 0.24) * 0.06 - this.scrollFactor * 0.12;
    }

    if (this.sweepActive) {
      this.sweepProgress += 0.042;
      if (this.sweepProgress >= 1) {
        this.sweepActive = false;
        this.sweepMesh.visible = false;
      } else {
        this.updateSweepMesh(this.sweepProgress);
      }
    }

    if (this.rippleActive) {
      this.rippleProgress += 0.028;
      if (this.rippleProgress >= 1) {
        this.rippleActive = false;
        this.backdropMat.uniforms.uRippleProgress.value = 0;
      } else {
        this.backdropMat.uniforms.uRippleProgress.value = this.rippleProgress;
      }
    }

    this.renderer.render(this.scene, this.camera);
  };

  public dispose(): void {
    this.disposed = true;
    cancelAnimationFrame(this.rafId);
    window.removeEventListener('resize', this.handleResize);
    window.removeEventListener('pointermove', this.handlePointerMove);
    this.renderer.dispose();
    this.renderer.domElement.remove();
  }
}
