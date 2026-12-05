import * as THREE from 'three';
import type { BookEntity } from '../data/models';
import type { BsbPalette } from '../theme/palettes';

export type StageMode = 'CODEX' | 'SCROLL' | 'CANON';

export interface CodexSpreadTextures {
  left: HTMLCanvasElement;
  right: HTMLCanvasElement;
  nextLeft?: HTMLCanvasElement;
  nextRight?: HTMLCanvasElement;
  prevLeft?: HTMLCanvasElement;
  prevRight?: HTMLCanvasElement;
}

export interface CanonBookHover {
  book: BookEntity;
  screenX: number;
  screenY: number;
}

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
    float fiber = noise(uv * vec2(180.0, 95.0) + vec2(0.0, uScroll * 2.5));
    float fine = noise(uv * 520.0);
    float grain = (fiber * 0.65 + fine * 0.35 - 0.5) * (uDark > 0.5 ? 0.025 : 0.032);

    float dist = distance(uv, uLightPos);
    float lamp = exp(-dist * dist * 1.65);
    vec3 warmGlow = mix(vec3(1.0, 0.96, 0.88), uAccentColor, 0.14);

    vec3 col = uBaseColor + vec3(grain);
    col += warmGlow * lamp * (uDark > 0.5 ? 0.06 : 0.045);

    // Subtle vignette at edges
    float vig = smoothstep(1.15, 0.25, distance(uv, vec2(0.5)));
    col *= mix(0.92, 1.0, vig);

    gl_FragColor = vec4(col, 1.0);
  }
`;

function createCurvedPageGeometry(
  width: number,
  height: number,
  side: 'left' | 'right',
  segX = 32,
  segY = 12,
): THREE.PlaneGeometry {
  const geom = new THREE.PlaneGeometry(width, height, segX, segY);
  const pos = geom.attributes.position;
  for (let i = 0; i < pos.count; i++) {
    const x = pos.getX(i);
    // Normalize u from 0 (spine) to 1 (outer edge), clamped to [0, 1] to avoid NaN in Math.pow
    const rawU = side === 'right' ? (x + width / 2) / width : (width / 2 - x) / width;
    const u = Math.max(0, Math.min(1, rawU));
    // Realistic open-book arch: dips at spine, rises gently, settles toward fore-edge
    const arch = Math.sin(u * Math.PI) * 0.19 - Math.pow(Math.max(0, 1 - u), 2.2) * 0.16;
    pos.setZ(i, arch);
  }
  geom.computeVertexNormals();
  return geom;
}

function createTurningLeafGeometry(width: number, height: number, segX = 36, segY = 12): THREE.PlaneGeometry {
  // Pivot is at x = 0 (the spine), extending to +width
  const geom = new THREE.PlaneGeometry(width, height, segX, segY);
  geom.translate(width / 2, 0, 0);
  return geom;
}

export class CodexScene {
  private container: HTMLElement;
  private renderer: THREE.WebGLRenderer;
  private scene: THREE.Scene;
  private camera: THREE.PerspectiveCamera;
  private rafId = 0;
  private disposed = false;
  private reducedMotion: boolean;

  private mode: StageMode = 'CODEX';
  private palette: BsbPalette;

  // Lights
  private keyLight: THREE.DirectionalLight;
  private fillLight: THREE.HemisphereLight;
  private rimLight: THREE.PointLight;

  // Atmospheric backdrop & motes
  private backdropMesh: THREE.Mesh;
  private backdropMat: THREE.ShaderMaterial;
  private motesPoints: THREE.Points;
  private motesMat: THREE.PointsMaterial;

  // 3D Codex group
  private codexGroup: THREE.Group;
  private leftCover: THREE.Mesh;
  private rightCover: THREE.Mesh;
  private spineMesh: THREE.Mesh;
  private leftStack: THREE.Mesh;
  private rightStack: THREE.Mesh;
  private leftPage: THREE.Mesh;
  private rightPage: THREE.Mesh;
  private leftPageMat: THREE.MeshStandardMaterial;
  private rightPageMat: THREE.MeshStandardMaterial;
  private coverMat: THREE.MeshStandardMaterial;
  private stackMat: THREE.MeshStandardMaterial;
  private goldTrimMat: THREE.MeshStandardMaterial;

  // Turning page leaf (front & back meshes sharing animated curl)
  private turnGroup: THREE.Group;
  private turnFrontMesh: THREE.Mesh;
  private turnBackMesh: THREE.Mesh;
  private turnFrontMat: THREE.MeshStandardMaterial;
  private turnBackMat: THREE.MeshStandardMaterial;
  private turnBasePositions: Float32Array;

  // Turn animation state
  private turnActive = false;
  private turnDirection: 1 | -1 = 1; // 1 = forward (right -> left), -1 = backward (left -> right)
  private turnProgress = 0; // 0..1
  private turnTarget = 0;
  private turnDragging = false;
  private onTurnComplete: ((dir: 1 | -1) => void) | null = null;

  // 3D Canon Shelf group
  private canonGroup: THREE.Group;
  private canonBookMeshes: Array<{
    mesh: THREE.Mesh;
    book: BookEntity;
    baseZ: number;
    targetZ: number;
    mats: THREE.MeshStandardMaterial[];
    tex: THREE.CanvasTexture;
  }> = [];
  private canonShelfLedges: THREE.Mesh[] = [];
  private hoveredCanonBook: BookEntity | null = null;
  private onCanonHover: ((hover: CanonBookHover | null) => void) | null = null;
  private onCanonSelect: ((book: BookEntity) => void) | null = null;

  // Pointer & camera damping
  private pointer = new THREE.Vector2(0, 0);
  private raycaster = new THREE.Raycaster();
  private camPosCurrent = new THREE.Vector3(0, -0.35, 6.2);
  private camPosTarget = new THREE.Vector3(0, -0.35, 6.2);
  private camLookCurrent = new THREE.Vector3(0, 0, 0);
  private camLookTarget = new THREE.Vector3(0, 0, 0);
  private scrollFactor = 0;
  private readingTiltEnabled = true;
  private ambientAtmosphere = true;
  private pageTurnAnimations = true;
  private portraitFocusSide: 'left' | 'right' = 'left';
  private codexZoom = 1.0;
  private codexPanX = 0;
  private codexPanY = 0;
  private canonPanX = 0;
  private canonTouchStartX: number | null = null;

  // Texture tracking for clean disposal
  private managedTextures: THREE.Texture[] = [];

  private readonly pageW = 2.38;
  private readonly pageH = 3.16;

  constructor(container: HTMLElement, initialPalette: BsbPalette) {
    this.container = container;
    this.palette = initialPalette;
    this.reducedMotion = window.matchMedia('(prefers-reduced-motion: reduce)').matches;

    this.scene = new THREE.Scene();
    this.scene.background = new THREE.Color(initialPalette.desk);

    const w = Math.max(1, container.clientWidth);
    const h = Math.max(1, container.clientHeight);
    this.camera = new THREE.PerspectiveCamera(36, w / h, 0.1, 60);
    this.camera.position.copy(this.camPosCurrent);

    this.renderer = new THREE.WebGLRenderer({
      antialias: true,
      alpha: false,
      powerPreference: 'high-performance',
    });
    this.renderer.setPixelRatio(Math.min(window.devicePixelRatio, 2));
    this.renderer.setSize(w, h);
    this.renderer.toneMapping = THREE.ACESFilmicToneMapping;
    this.renderer.toneMappingExposure = 1.04;
    this.renderer.shadowMap.enabled = true;
    this.renderer.shadowMap.type = THREE.PCFSoftShadowMap;
    container.appendChild(this.renderer.domElement);

    // Studio editorial lighting
    this.fillLight = new THREE.HemisphereLight('#fff9ef', '#4a3d31', 0.95);
    this.scene.add(this.fillLight);

    this.keyLight = new THREE.DirectionalLight('#fff5e6', 1.25);
    this.keyLight.position.set(2.4, 3.6, 5.2);
    this.keyLight.castShadow = true;
    this.keyLight.shadow.mapSize.set(1024, 1024);
    this.keyLight.shadow.bias = -0.0005;
    this.scene.add(this.keyLight);

    this.rimLight = new THREE.PointLight('#f5cfa0', 0.55, 16);
    this.rimLight.position.set(-3.5, 2.2, 3.2);
    this.scene.add(this.rimLight);

    // Atmospheric rag-paper backdrop plane
    this.backdropMat = new THREE.ShaderMaterial({
      vertexShader: PAPER_VERTEX_SHADER,
      fragmentShader: PAPER_FRAGMENT_SHADER,
      uniforms: {
        uBaseColor: { value: new THREE.Color(initialPalette.desk) },
        uAccentColor: { value: new THREE.Color(initialPalette.accent) },
        uLightPos: { value: new THREE.Vector2(0.55, 0.62) },
        uTime: { value: 0 },
        uDark: { value: initialPalette.isDark ? 1 : 0 },
        uScroll: { value: 0 },
      },
      depthWrite: false,
    });
    this.backdropMesh = new THREE.Mesh(new THREE.PlaneGeometry(24, 15), this.backdropMat);
    this.backdropMesh.position.set(0, 0, -3.5);
    this.scene.add(this.backdropMesh);

    // Ultra-subtle ambient dust motes
    const moteCount = 54;
    const motePos = new Float32Array(moteCount * 3);
    for (let i = 0; i < moteCount; i++) {
      motePos[i * 3] = (Math.random() - 0.5) * 9.5;
      motePos[i * 3 + 1] = (Math.random() - 0.5) * 5.8;
      motePos[i * 3 + 2] = -1.2 + Math.random() * 3.8;
    }
    const moteGeom = new THREE.BufferGeometry();
    moteGeom.setAttribute('position', new THREE.BufferAttribute(motePos, 3));
    this.motesMat = new THREE.PointsMaterial({
      color: initialPalette.goldLeaf,
      size: 0.032,
      transparent: true,
      opacity: 0.22,
      depthWrite: false,
    });
    this.motesPoints = new THREE.Points(moteGeom, this.motesMat);
    this.scene.add(this.motesPoints);

    // 3D Codex assembly
    this.codexGroup = new THREE.Group();
    this.scene.add(this.codexGroup);

    this.coverMat = new THREE.MeshStandardMaterial({
      color: initialPalette.cover,
      roughness: 0.82,
      metalness: 0.06,
    });
    this.stackMat = new THREE.MeshStandardMaterial({
      color: initialPalette.surface,
      roughness: 0.9,
      metalness: 0.02,
    });
    this.goldTrimMat = new THREE.MeshStandardMaterial({
      color: initialPalette.goldLeaf,
      roughness: 0.35,
      metalness: 0.72,
    });

    const coverW = this.pageW + 0.16;
    const coverH = this.pageH + 0.2;
    const coverGeom = new THREE.BoxGeometry(coverW, coverH, 0.06);
    this.leftCover = new THREE.Mesh(coverGeom, this.coverMat);
    this.leftCover.position.set(-coverW / 2 - 0.03, 0, -0.46);
    this.leftCover.receiveShadow = true;
    this.codexGroup.add(this.leftCover);

    this.rightCover = new THREE.Mesh(coverGeom, this.coverMat);
    this.rightCover.position.set(coverW / 2 + 0.03, 0, -0.46);
    this.rightCover.receiveShadow = true;
    this.codexGroup.add(this.rightCover);

    // Spine binding
    this.spineMesh = new THREE.Mesh(new THREE.BoxGeometry(0.22, coverH, 0.12), this.coverMat);
    this.spineMesh.position.set(0, 0, -0.47);
    this.codexGroup.add(this.spineMesh);

    // Subtle cloth bookmark ribbon: emerges only from the bottom of the spine with a swallowtail V-notch
    const ribbonShape = new THREE.Shape();
    ribbonShape.moveTo(-0.032, 0.2);
    ribbonShape.lineTo(0.032, 0.2);
    ribbonShape.lineTo(0.032, -0.44);
    ribbonShape.lineTo(0, -0.36);
    ribbonShape.lineTo(-0.032, -0.44);
    ribbonShape.closePath();
    const ribbon = new THREE.Mesh(new THREE.ShapeGeometry(ribbonShape), this.goldTrimMat);
    ribbon.position.set(0.01, -this.pageH / 2 - 0.04, -0.2);
    ribbon.rotation.z = 0.05;
    this.codexGroup.add(ribbon);

    // Procedural fine horizontal paper-sheet striations for the page-block edges
    const edgeCanvas = document.createElement('canvas');
    edgeCanvas.width = 64;
    edgeCanvas.height = 128;
    const eCtx = edgeCanvas.getContext('2d');
    if (eCtx) {
      eCtx.fillStyle = '#e5dccb';
      eCtx.fillRect(0, 0, 64, 128);
      for (let i = 0; i < 64; i += 3) {
        eCtx.fillStyle = i % 6 === 0 ? 'rgba(0,0,0,0.14)' : 'rgba(255,255,255,0.18)';
        eCtx.fillRect(i, 0, 1, 128);
      }
    }
    const edgeTex = new THREE.CanvasTexture(edgeCanvas);
    edgeTex.colorSpace = THREE.SRGBColorSpace;
    this.stackMat.map = edgeTex;

    // Page stacks: front face always sits at z = -0.185 (strictly behind curved page minimum z = -0.16)
    this.leftStack = new THREE.Mesh(
      new THREE.BoxGeometry(this.pageW - 0.04, this.pageH - 0.04, 0.14),
      this.stackMat,
    );
    this.leftStack.position.set(-this.pageW / 2 - 0.01, 0, -0.25);
    this.codexGroup.add(this.leftStack);

    this.rightStack = new THREE.Mesh(
      new THREE.BoxGeometry(this.pageW - 0.04, this.pageH - 0.04, 0.14),
      this.stackMat,
    );
    this.rightStack.position.set(this.pageW / 2 + 0.01, 0, -0.25);
    this.codexGroup.add(this.rightStack);

    // Left & Right open curved pages (emissiveMap preserves true archival paper luminosity & dark-mode legibility)
    this.leftPageMat = new THREE.MeshStandardMaterial({
      color: '#ffffff',
      emissive: '#ffffff',
      emissiveIntensity: initialPalette.isDark ? 0.52 : 0.28,
      roughness: 0.9,
      metalness: 0.0,
    });
    this.rightPageMat = new THREE.MeshStandardMaterial({
      color: '#ffffff',
      emissive: '#ffffff',
      emissiveIntensity: initialPalette.isDark ? 0.52 : 0.28,
      roughness: 0.9,
      metalness: 0.0,
    });

    this.leftPage = new THREE.Mesh(createCurvedPageGeometry(this.pageW, this.pageH, 'left'), this.leftPageMat);
    this.leftPage.position.set(-this.pageW / 2 - 0.005, 0, 0);
    this.leftPage.receiveShadow = true;
    this.codexGroup.add(this.leftPage);

    this.rightPage = new THREE.Mesh(createCurvedPageGeometry(this.pageW, this.pageH, 'right'), this.rightPageMat);
    this.rightPage.position.set(this.pageW / 2 + 0.005, 0, 0);
    this.rightPage.receiveShadow = true;
    this.codexGroup.add(this.rightPage);

    // Turning leaf (front + back)
    this.turnGroup = new THREE.Group();
    this.turnGroup.visible = false;
    this.codexGroup.add(this.turnGroup);

    const turnGeomFront = createTurningLeafGeometry(this.pageW, this.pageH);
    const turnGeomBack = createTurningLeafGeometry(this.pageW, this.pageH);
    // Flip UV horizontally on back face so text reads properly after 180deg flip
    const backUv = turnGeomBack.attributes.uv;
    for (let i = 0; i < backUv.count; i++) {
      backUv.setX(i, 1 - backUv.getX(i));
    }
    this.turnBasePositions = new Float32Array(turnGeomFront.attributes.position.array);

    this.turnFrontMat = new THREE.MeshStandardMaterial({
      color: '#ffffff',
      emissive: '#ffffff',
      emissiveIntensity: initialPalette.isDark ? 0.52 : 0.28,
      roughness: 0.88,
      metalness: 0.0,
      side: THREE.FrontSide,
    });
    this.turnBackMat = new THREE.MeshStandardMaterial({
      color: '#ffffff',
      emissive: '#ffffff',
      emissiveIntensity: initialPalette.isDark ? 0.52 : 0.28,
      roughness: 0.88,
      metalness: 0.0,
      side: THREE.BackSide,
    });

    this.turnFrontMesh = new THREE.Mesh(turnGeomFront, this.turnFrontMat);
    this.turnFrontMesh.castShadow = true;
    this.turnBackMesh = new THREE.Mesh(turnGeomBack, this.turnBackMat);
    this.turnBackMesh.castShadow = true;
    this.turnGroup.add(this.turnFrontMesh, this.turnBackMesh);

    // 3D Canon Shelf group (positioned behind/above, brought into view in CANON mode)
    this.canonGroup = new THREE.Group();
    this.canonGroup.visible = false;
    this.scene.add(this.canonGroup);

    this.applyPalette(initialPalette);
    this.updateCameraTargets();

    window.addEventListener('resize', this.handleResize);
    window.addEventListener('pointermove', this.handlePointerMove);
    this.renderer.domElement.addEventListener('click', this.handleCanvasClick);
    this.renderer.domElement.addEventListener('touchstart', this.handleCanonTouchStart, { passive: true });
    this.renderer.domElement.addEventListener('touchmove', this.handleCanonTouchMove, { passive: true });
    this.renderer.domElement.addEventListener('touchend', this.handleCanonTouchEnd, { passive: true });

    this.animate();
  }

  private createCanvasTexture(canvas: HTMLCanvasElement): THREE.CanvasTexture {
    const tex = new THREE.CanvasTexture(canvas);
    tex.colorSpace = THREE.SRGBColorSpace;
    tex.anisotropy = Math.min(8, this.renderer.capabilities.getMaxAnisotropy());
    tex.minFilter = THREE.LinearMipmapLinearFilter;
    tex.magFilter = THREE.LinearFilter;
    tex.needsUpdate = true;
    this.managedTextures.push(tex);
    return tex;
  }

  public setSpreadTextures(spread: CodexSpreadTextures): void {
    // Dispose older textures beyond a small pool
    while (this.managedTextures.length > 12) {
      const old = this.managedTextures.shift();
      old?.dispose();
    }

    const leftTex = this.createCanvasTexture(spread.left);
    this.leftPageMat.map = leftTex;
    this.leftPageMat.emissiveMap = leftTex;
    this.leftPageMat.needsUpdate = true;

    const rightTex = this.createCanvasTexture(spread.right);
    this.rightPageMat.map = rightTex;
    this.rightPageMat.emissiveMap = rightTex;
    this.rightPageMat.needsUpdate = true;

    if (spread.nextLeft) {
      const nextLeftTex = this.createCanvasTexture(spread.nextLeft);
      this.turnBackMat.map = nextLeftTex;
      this.turnBackMat.emissiveMap = nextLeftTex;
      this.turnBackMat.needsUpdate = true;
    }
    this.turnFrontMat.map = rightTex;
    this.turnFrontMat.emissiveMap = rightTex;
    this.turnFrontMat.needsUpdate = true;
  }

  public setBookProgress(ratio: number): void {
    const clamped = Math.max(0.06, Math.min(0.94, ratio));
    const totalThickness = 0.26;
    const leftThick = Math.max(0.03, totalThickness * clamped);
    const rightThick = Math.max(0.03, totalThickness * (1 - clamped));

    // Anchor front face strictly at z = -0.185 so the curved pages (min z = -0.16) never clip!
    const stackFrontZ = -0.185;
    this.leftStack.scale.z = leftThick / 0.14;
    this.leftStack.position.z = stackFrontZ - leftThick / 2;

    this.rightStack.scale.z = rightThick / 0.14;
    this.rightStack.position.z = stackFrontZ - rightThick / 2;
  }

  public triggerPageTurn(
    direction: 1 | -1,
    frontCanvas: HTMLCanvasElement,
    backCanvas: HTMLCanvasElement,
    underLeftCanvas: HTMLCanvasElement,
    underRightCanvas: HTMLCanvasElement,
    onComplete: (dir: 1 | -1) => void,
  ): void {
    if (this.reducedMotion || !this.pageTurnAnimations) {
      onComplete(direction);
      return;
    }

    this.turnDirection = direction;
    this.turnActive = true;
    this.turnDragging = false;
    this.onTurnComplete = onComplete;

    const underLeftTex = this.createCanvasTexture(underLeftCanvas);
    this.leftPageMat.map = underLeftTex;
    this.leftPageMat.emissiveMap = underLeftTex;
    this.leftPageMat.needsUpdate = true;

    const underRightTex = this.createCanvasTexture(underRightCanvas);
    this.rightPageMat.map = underRightTex;
    this.rightPageMat.emissiveMap = underRightTex;
    this.rightPageMat.needsUpdate = true;

    const frontTex = this.createCanvasTexture(frontCanvas);
    this.turnFrontMat.map = frontTex;
    this.turnFrontMat.emissiveMap = frontTex;
    this.turnFrontMat.needsUpdate = true;

    const backTex = this.createCanvasTexture(backCanvas);
    this.turnBackMat.map = backTex;
    this.turnBackMat.emissiveMap = backTex;
    this.turnBackMat.needsUpdate = true;

    this.turnProgress = direction === 1 ? 0.0 : 1.0;
    this.turnTarget = direction === 1 ? 1.0 : 0.0;
    this.turnGroup.visible = true;
    this.deformTurningLeaf(this.turnProgress);
  }

  public setReadingTiltEnabled(enabled: boolean): void {
    this.readingTiltEnabled = enabled;
  }

  public setAmbientAtmosphere(enabled: boolean): void {
    this.ambientAtmosphere = enabled;
    this.motesPoints.visible = enabled;
    this.backdropMesh.visible = enabled;
  }

  public setPageTurnAnimations(enabled: boolean): void {
    this.pageTurnAnimations = enabled;
  }

  public setPortraitFocusSide(side: 'left' | 'right'): void {
    this.portraitFocusSide = side;
    this.codexPanX = 0;
    this.codexPanY = 0;
    this.updateCameraTargets();
  }

  public setCodexZoom(zoom: number): void {
    const clamped = Math.max(0.85, Math.min(1.85, zoom));
    this.codexZoom = clamped;
    if (clamped <= 1.02) {
      this.codexPanX = 0;
      this.codexPanY = 0;
    } else {
      const maxPanX = (clamped - 1) * 1.9;
      const maxPanY = (clamped - 1) * 1.25;
      this.codexPanX = Math.max(-maxPanX, Math.min(maxPanX, this.codexPanX));
      this.codexPanY = Math.max(-maxPanY, Math.min(maxPanY, this.codexPanY));
    }
    this.updateCameraTargets();
  }

  public panCodexBy(deltaNormX: number, deltaNormY: number): void {
    if (this.codexZoom <= 1.02) return;
    const scale = 2.6 / this.codexZoom;
    const maxPanX = (this.codexZoom - 1) * 1.9;
    const maxPanY = (this.codexZoom - 1) * 1.25;
    this.codexPanX = Math.max(-maxPanX, Math.min(maxPanX, this.codexPanX - deltaNormX * scale));
    this.codexPanY = Math.max(-maxPanY, Math.min(maxPanY, this.codexPanY + deltaNormY * scale));
    this.updateCameraTargets();
  }

  public resetCodexPan(): void {
    this.codexPanX = 0;
    this.codexPanY = 0;
    this.updateCameraTargets();
  }

  public setScrollFactor(factor: number): void {
    this.scrollFactor = factor;
    this.backdropMat.uniforms.uScroll.value = factor;
  }

  public setMode(nextMode: StageMode): void {
    this.mode = nextMode;
    this.codexGroup.visible = nextMode === 'CODEX';
    this.canonGroup.visible = nextMode === 'CANON';
    this.updateCameraTargets();
  }

  public setCanonCallbacks(
    onHover: ((hover: CanonBookHover | null) => void) | null,
    onSelect: ((book: BookEntity) => void) | null,
  ): void {
    this.onCanonHover = onHover;
    this.onCanonSelect = onSelect;
  }

  private createSpineLabelTexture(
    code: string,
    bgHex: string,
    textHex: string,
    goldHex: string,
    isVisited: boolean,
  ): THREE.CanvasTexture {
    const c = document.createElement('canvas');
    c.width = 64;
    c.height = 256;
    const ctx = c.getContext('2d');
    if (ctx) {
      ctx.fillStyle = bgHex;
      ctx.fillRect(0, 0, 64, 256);

      // Subtle gilded top & bottom spine bands
      ctx.fillStyle = goldHex;
      ctx.globalAlpha = isVisited ? 0.92 : 0.45;
      ctx.fillRect(4, 14, 56, 4);
      ctx.fillRect(4, 238, 56, 4);
      ctx.globalAlpha = 1;

      // Vertical spine code
      ctx.save();
      ctx.translate(32, 128);
      ctx.rotate(-Math.PI / 2);
      ctx.fillStyle = textHex;
      ctx.font = '600 22px Georgia, serif';
      ctx.textAlign = 'center';
      ctx.textBaseline = 'middle';
      ctx.fillText(code.toUpperCase(), 0, 0);
      ctx.restore();
    }
    const tex = new THREE.CanvasTexture(c);
    tex.colorSpace = THREE.SRGBColorSpace;
    tex.anisotropy = 4;
    return tex;
  }

  public buildCanonShelf(
    books: BookEntity[],
    currentBookId: number,
    visitedByBook: Record<number, number[]>,
  ): void {
    for (const item of this.canonBookMeshes) {
      item.mesh.geometry.dispose();
      item.mats.forEach((m) => m.dispose());
      item.tex.dispose();
      this.canonGroup.remove(item.mesh);
    }
    this.canonBookMeshes = [];
    for (const ledge of this.canonShelfLedges) {
      ledge.geometry.dispose();
      (ledge.material as THREE.Material).dispose();
      this.canonGroup.remove(ledge);
    }
    this.canonShelfLedges = [];

    const otBooks = books.filter((b) => b.testament === 'OT');
    const ntBooks = books.filter((b) => b.testament === 'NT');

    const placeTier = (tierBooks: BookEntity[], yOffset: number, isNt: boolean) => {
      const gap = 0.024;
      const widths = tierBooks.map((b) => 0.095 + Math.min(0.085, Math.sqrt(b.chapterCount) * 0.01));
      const totalW = widths.reduce((a, b) => a + b, 0) + gap * Math.max(0, tierBooks.length - 1);
      let cursorX = -totalW / 2;

      // Architectural shelf ledge under each tier (subtle warm stone/paper tone, never harsh black)
      const ledgeMat = new THREE.MeshStandardMaterial({
        color: this.palette.isDark ? this.palette.surface : this.palette.surfaceSubtle,
        emissive: this.palette.isDark ? this.palette.surface : this.palette.hairline,
        emissiveIntensity: 0.25,
        roughness: 0.85,
        metalness: 0.04,
      });
      const ledge = new THREE.Mesh(new THREE.BoxGeometry(totalW + 0.35, 0.028, 0.64), ledgeMat);
      ledge.position.set(0, yOffset - 0.016, -0.02);
      ledge.receiveShadow = true;
      this.canonGroup.add(ledge);
      this.canonShelfLedges.push(ledge);

      tierBooks.forEach((book, idx) => {
        const w = widths[idx];
        const h = 0.68 + Math.min(0.22, Math.log10(book.verseCount + 10) * 0.06);
        const d = 0.56;
        const isCurrent = book.id === currentBookId;
        const visitedCount = visitedByBook[book.id]?.length ?? 0;
        const isVisited = visitedCount > 0;

        // Warm archival leather/cloth tones so spines are distinct and never black silhouettes
        const spineBg = isCurrent
          ? this.palette.accent
          : isNt
            ? this.palette.isDark
              ? '#344152'
              : '#5A6772'
            : this.palette.isDark
              ? '#493B31'
              : '#6A5243';
        const spineText = '#F6F1E6';

        const tex = this.createSpineLabelTexture(
          book.code,
          spineBg,
          spineText,
          this.palette.goldLeaf,
          isVisited || isCurrent,
        );

        const bodyMat = new THREE.MeshStandardMaterial({
          color: spineBg,
          roughness: isCurrent ? 0.45 : 0.74,
          metalness: isCurrent ? 0.15 : 0.05,
        });
        const frontMat = new THREE.MeshStandardMaterial({
          map: tex,
          roughness: 0.65,
          metalness: 0.08,
        });
        const pageTopMat = new THREE.MeshStandardMaterial({
          color: this.palette.paper,
          roughness: 0.9,
        });

        // BoxGeometry face order: +x, -x, +y (top pages), -y, +z (front spine), -z
        const mats = [bodyMat, bodyMat, pageTopMat, bodyMat, frontMat, bodyMat];
        const geom = new THREE.BoxGeometry(w, h, d);
        const mesh = new THREE.Mesh(geom, mats);
        const baseZ = isCurrent ? 0.24 : 0;
        mesh.position.set(cursorX + w / 2, yOffset + h / 2, baseZ);
        mesh.castShadow = true;
        mesh.receiveShadow = true;
        mesh.userData = { book };
        this.canonGroup.add(mesh);
        this.canonBookMeshes.push({ mesh, book, baseZ, targetZ: baseZ, mats, tex });

        cursorX += w + gap;
      });
    };

    // Place both OT and NT cleanly centered in the upper visible half above the bottom picker drawer
    placeTier(otBooks, 1.02, false);
    placeTier(ntBooks, 0.08, true);
  }

  public applyPalette(palette: BsbPalette): void {
    this.palette = palette;
    this.scene.background = new THREE.Color(palette.desk);
    this.backdropMat.uniforms.uBaseColor.value.set(palette.desk);
    this.backdropMat.uniforms.uAccentColor.value.set(palette.accent);
    this.backdropMat.uniforms.uDark.value = palette.isDark ? 1 : 0;

    this.coverMat.color.set(palette.cover);
    this.stackMat.color.set(palette.surface);
    this.goldTrimMat.color.set(palette.goldLeaf);
    this.motesMat.color.set(palette.goldLeaf);
    this.motesMat.opacity = palette.theme === 'AMOLED_DARK' ? 0.0 : palette.isDark ? 0.16 : 0.2;

    const pageLum = palette.isDark ? 0.56 : 0.30;
    this.leftPageMat.emissiveIntensity = pageLum;
    this.rightPageMat.emissiveIntensity = pageLum;
    this.turnFrontMat.emissiveIntensity = pageLum;
    this.turnBackMat.emissiveIntensity = pageLum;

    this.keyLight.intensity = palette.isDark ? 1.1 : 1.38;
    this.fillLight.intensity = palette.isDark ? 0.85 : 1.12;
  }

  private updateCameraTargets(): void {
    const aspect = this.container.clientWidth / Math.max(1, this.container.clientHeight);
    const tanHalfFov = Math.tan(THREE.MathUtils.degToRad(this.camera.fov / 2));

    if (this.mode === 'CODEX') {
      const zoomDiv = Math.max(0.85, Math.min(1.85, this.codexZoom));
      if (aspect < 0.85) {
        // Portrait mobile: frame the single active 3D page cleanly at full width so text is crisp & uncropped
        const focusX =
          (this.portraitFocusSide === 'left' ? -this.pageW / 2 - 0.04 : this.pageW / 2 + 0.04) +
          this.codexPanX;
        const neededW = this.pageW + 0.28;
        const zByWidth = neededW / (2 * tanHalfFov * Math.max(0.35, aspect));
        const baseZ = Math.max(6.2, Math.min(11.5, zByWidth)) / zoomDiv;
        this.camPosTarget.set(focusX, -0.1 + this.codexPanY, baseZ);
        this.camLookTarget.set(focusX, -0.08 + this.codexPanY, 0);
      } else {
        // Landscape / Desktop: frame the full 2-page spread with generous breathing room
        const spreadW = this.pageW * 2 + 0.7;
        const zByWidth = spreadW / (2 * tanHalfFov * aspect);
        const baseZ = Math.max(6.25, zByWidth) / zoomDiv;
        this.camPosTarget.set(this.codexPanX, -0.16 + this.codexPanY, baseZ);
        this.camLookTarget.set(this.codexPanX, -0.12 + this.codexPanY, 0);
      }
    } else if (this.mode === 'CANON') {
      if (aspect < 1.0) {
        // Portrait mobile: center OT + NT shelves cleanly in the upper half above the drawer, pan-able horizontally
        const baseZ = 10.6;
        this.camPosTarget.set(this.canonPanX, 0.36, baseZ);
        this.camLookTarget.set(this.canonPanX, 0.22, 0);
      } else {
        const baseZ = aspect < 1.35 ? 8.2 : 7.25;
        this.camPosTarget.set(0, 0.14, baseZ);
        this.camLookTarget.set(0, 0.04, 0);
      }
    } else {
      this.camPosTarget.set(0, 0, 5.5);
      this.camLookTarget.set(0, 0, -2);
    }
  }

  private deformTurningLeaf(progress: number): void {
    // progress: 0 = resting flat on right page, 1 = resting flat on left page
    const angle = progress * Math.PI;
    const sinLift = Math.sin(angle);
    const applyTo = (geom: THREE.BufferGeometry) => {
      const pos = geom.attributes.position;
      for (let i = 0; i < pos.count; i++) {
        const bx = this.turnBasePositions[i * 3];
        const by = this.turnBasePositions[i * 3 + 1];
        const u = bx / this.pageW; // 0 at spine -> 1 at outer edge

        // Natural paper lag & curl as the leaf sweeps across
        const curlAngle = angle - Math.sin(u * Math.PI * 0.5) * sinLift * 0.42;
        const clampedAngle = Math.max(0, Math.min(Math.PI, curlAngle));
        const x = Math.cos(clampedAngle) * bx;
        const z =
          Math.sin(clampedAngle) * bx +
          Math.sin(u * Math.PI) * (0.19 * (1 - sinLift) + 0.12 * sinLift) +
          0.02;
        // Slight vertical flex at the outer corner during turn
        const y = by - Math.pow(u, 2) * sinLift * 0.035;
        pos.setXYZ(i, x, y, z);
      }
      pos.needsUpdate = true;
      geom.computeVertexNormals();
    };
    applyTo(this.turnFrontMesh.geometry);
    applyTo(this.turnBackMesh.geometry);
  }

  private handleResize = (): void => {
    if (this.disposed) return;
    const w = Math.max(1, this.container.clientWidth);
    const h = Math.max(1, this.container.clientHeight);
    this.camera.aspect = w / h;
    this.camera.updateProjectionMatrix();
    this.renderer.setSize(w, h);
    this.updateCameraTargets();
  };

  private handlePointerMove = (e: PointerEvent): void => {
    const rect = this.renderer.domElement.getBoundingClientRect();
    const nx = ((e.clientX - rect.left) / Math.max(1, rect.width)) * 2 - 1;
    const ny = -((e.clientY - rect.top) / Math.max(1, rect.height)) * 2 + 1;
    this.pointer.set(nx, ny);

    // Update shader desk-lamp highlight
    this.backdropMat.uniforms.uLightPos.value.set(0.5 + nx * 0.16, 0.55 + ny * 0.14);

    if (this.mode === 'CANON' && this.canonBookMeshes.length > 0) {
      this.raycaster.setFromCamera(this.pointer, this.camera);
      const hits = this.raycaster.intersectObjects(this.canonBookMeshes.map((b) => b.mesh));
      const hitBook = (hits[0]?.object.userData?.book as BookEntity | undefined) ?? null;

      for (const item of this.canonBookMeshes) {
        item.targetZ = item.book.id === hitBook?.id ? item.baseZ + 0.34 : item.baseZ;
      }

      if (hitBook?.id !== this.hoveredCanonBook?.id) {
        this.hoveredCanonBook = hitBook;
        this.renderer.domElement.style.cursor = hitBook ? 'pointer' : 'default';
      }
      if (hitBook) {
        this.onCanonHover?.({ book: hitBook, screenX: e.clientX, screenY: e.clientY });
      } else {
        this.onCanonHover?.(null);
      }
    }
  };

  private handleCanonTouchStart = (e: TouchEvent): void => {
    if (this.mode !== 'CANON' || e.touches.length !== 1) return;
    this.canonTouchStartX = e.touches[0].clientX;
  };

  private handleCanonTouchMove = (e: TouchEvent): void => {
    if (this.mode !== 'CANON' || e.touches.length !== 1 || this.canonTouchStartX == null) return;
    const dx = e.touches[0].clientX - this.canonTouchStartX;
    this.canonTouchStartX = e.touches[0].clientX;
    this.canonPanX = Math.max(-2.1, Math.min(2.1, this.canonPanX - dx * 0.012));
    this.updateCameraTargets();
  };

  private handleCanonTouchEnd = (): void => {
    this.canonTouchStartX = null;
  };

  private handleCanvasClick = (e: MouseEvent): void => {
    if (this.mode === 'CANON' && this.canonBookMeshes.length > 0) {
      // Always raycast on click/tap so mobile touch works without a preceding hover event
      const rect = this.renderer.domElement.getBoundingClientRect();
      const nx = ((e.clientX - rect.left) / Math.max(1, rect.width)) * 2 - 1;
      const ny = -((e.clientY - rect.top) / Math.max(1, rect.height)) * 2 + 1;
      this.raycaster.setFromCamera(new THREE.Vector2(nx, ny), this.camera);
      const hits = this.raycaster.intersectObjects(this.canonBookMeshes.map((b) => b.mesh));
      const hitBook = (hits[0]?.object.userData?.book as BookEntity | undefined) ?? this.hoveredCanonBook;
      if (hitBook) {
        this.onCanonSelect?.(hitBook);
      }
    }
  };

  private animate = (): void => {
    if (this.disposed) return;
    this.rafId = requestAnimationFrame(this.animate);

    const t = performance.now() * 0.001;
    this.backdropMat.uniforms.uTime.value = t;

    // Gentle camera parallax & mode transition damping
    const tiltAmt = this.mode === 'CODEX' && this.readingTiltEnabled && !this.reducedMotion ? 0.18 : 0.05;
    const desiredX = this.camPosTarget.x + this.pointer.x * tiltAmt;
    const desiredY = this.camPosTarget.y + this.pointer.y * tiltAmt * 0.65;
    this.camPosCurrent.x += (desiredX - this.camPosCurrent.x) * 0.06;
    this.camPosCurrent.y += (desiredY - this.camPosCurrent.y) * 0.06;
    this.camPosCurrent.z += (this.camPosTarget.z - this.camPosCurrent.z) * 0.07;

    this.camLookCurrent.lerp(this.camLookTarget, 0.08);
    this.camera.position.copy(this.camPosCurrent);
    this.camera.lookAt(this.camLookCurrent);

    // Subtle floating dust motes
    if (!this.reducedMotion && this.ambientAtmosphere && this.motesMat.opacity > 0.01) {
      this.motesPoints.rotation.y = Math.sin(t * 0.08) * 0.05;
      this.motesPoints.position.y = Math.sin(t * 0.25) * 0.06 - this.scrollFactor * 0.12;
    }

    // Animate 3D page turn
    if (this.turnActive && !this.turnDragging) {
      const speed = 0.078;
      const diff = this.turnTarget - this.turnProgress;
      if (Math.abs(diff) < 0.015) {
        this.turnProgress = this.turnTarget;
        this.deformTurningLeaf(this.turnProgress);
        this.turnActive = false;
        this.turnGroup.visible = false;
        const cb = this.onTurnComplete;
        this.onTurnComplete = null;
        cb?.(this.turnDirection);
      } else {
        this.turnProgress += Math.sign(diff) * Math.max(0.024, Math.abs(diff) * speed * 2.2);
        this.turnProgress = Math.max(0, Math.min(1, this.turnProgress));
        this.deformTurningLeaf(this.turnProgress);
      }
    }

    // Smoothly pull out hovered canon volumes
    if (this.mode === 'CANON') {
      for (const item of this.canonBookMeshes) {
        item.mesh.position.z += (item.targetZ - item.mesh.position.z) * 0.14;
      }
    }

    this.renderer.render(this.scene, this.camera);
  };

  public dispose(): void {
    this.disposed = true;
    cancelAnimationFrame(this.rafId);
    window.removeEventListener('resize', this.handleResize);
    window.removeEventListener('pointermove', this.handlePointerMove);
    this.renderer.domElement.removeEventListener('click', this.handleCanvasClick);
    this.renderer.domElement.removeEventListener('touchstart', this.handleCanonTouchStart);
    this.renderer.domElement.removeEventListener('touchmove', this.handleCanonTouchMove);
    this.renderer.domElement.removeEventListener('touchend', this.handleCanonTouchEnd);

    for (const item of this.canonBookMeshes) {
      item.mesh.geometry.dispose();
      item.mats.forEach((m) => m.dispose());
      item.tex.dispose();
    }
    for (const ledge of this.canonShelfLedges) {
      ledge.geometry.dispose();
      (ledge.material as THREE.Material).dispose();
    }
    for (const tex of this.managedTextures) tex.dispose();
    this.managedTextures = [];
    this.renderer.dispose();
    this.renderer.domElement.remove();
  }
}
