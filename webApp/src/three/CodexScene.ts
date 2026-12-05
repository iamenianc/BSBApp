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
    // Normalize u from 0 (spine) to 1 (outer edge)
    const u = side === 'right' ? (x + width / 2) / width : (width / 2 - x) / width;
    // Realistic open-book arch: dips at spine, rises gently, settles toward fore-edge
    const arch = Math.sin(u * Math.PI) * 0.19 - Math.pow(1 - u, 2.2) * 0.16;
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
    mat: THREE.MeshStandardMaterial;
  }> = [];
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

    const coverW = this.pageW + 0.14;
    const coverH = this.pageH + 0.18;
    const coverGeom = new THREE.BoxGeometry(coverW, coverH, 0.06);
    this.leftCover = new THREE.Mesh(coverGeom, this.coverMat);
    this.leftCover.position.set(-coverW / 2 - 0.03, 0, -0.22);
    this.leftCover.receiveShadow = true;
    this.codexGroup.add(this.leftCover);

    this.rightCover = new THREE.Mesh(coverGeom, this.coverMat);
    this.rightCover.position.set(coverW / 2 + 0.03, 0, -0.22);
    this.rightCover.receiveShadow = true;
    this.codexGroup.add(this.rightCover);

    // Spine binding
    this.spineMesh = new THREE.Mesh(new THREE.BoxGeometry(0.18, coverH, 0.11), this.coverMat);
    this.spineMesh.position.set(0, 0, -0.24);
    this.codexGroup.add(this.spineMesh);

    // Subtle gilded spine ribbon marker
    const ribbon = new THREE.Mesh(new THREE.BoxGeometry(0.05, coverH + 0.36, 0.01), this.goldTrimMat);
    ribbon.position.set(0.03, -0.16, -0.14);
    this.codexGroup.add(ribbon);

    // Page stacks (dynamic thickness based on Bible progress)
    this.leftStack = new THREE.Mesh(new THREE.BoxGeometry(this.pageW, this.pageH, 0.14), this.stackMat);
    this.leftStack.position.set(-this.pageW / 2 - 0.01, 0, -0.12);
    this.codexGroup.add(this.leftStack);

    this.rightStack = new THREE.Mesh(new THREE.BoxGeometry(this.pageW, this.pageH, 0.14), this.stackMat);
    this.rightStack.position.set(this.pageW / 2 + 0.01, 0, -0.12);
    this.codexGroup.add(this.rightStack);

    // Left & Right open curved pages
    this.leftPageMat = new THREE.MeshStandardMaterial({
      color: '#ffffff',
      roughness: 0.88,
      metalness: 0.0,
    });
    this.rightPageMat = new THREE.MeshStandardMaterial({
      color: '#ffffff',
      roughness: 0.88,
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
      roughness: 0.86,
      metalness: 0.0,
      side: THREE.FrontSide,
    });
    this.turnBackMat = new THREE.MeshStandardMaterial({
      color: '#ffffff',
      roughness: 0.86,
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

    this.leftPageMat.map = this.createCanvasTexture(spread.left);
    this.leftPageMat.needsUpdate = true;

    this.rightPageMat.map = this.createCanvasTexture(spread.right);
    this.rightPageMat.needsUpdate = true;

    if (spread.nextLeft) {
      this.turnBackMat.map = this.createCanvasTexture(spread.nextLeft);
      this.turnBackMat.needsUpdate = true;
    }
    this.turnFrontMat.map = this.rightPageMat.map;
    this.turnFrontMat.needsUpdate = true;
  }

  public setBookProgress(ratio: number): void {
    const clamped = Math.max(0.05, Math.min(0.95, ratio));
    const totalThickness = 0.30;
    const leftThick = Math.max(0.03, totalThickness * clamped);
    const rightThick = Math.max(0.03, totalThickness * (1 - clamped));

    this.leftStack.scale.z = leftThick / 0.14;
    this.leftStack.position.z = -0.19 + leftThick / 2;

    this.rightStack.scale.z = rightThick / 0.14;
    this.rightStack.position.z = -0.19 + rightThick / 2;
  }

  public triggerPageTurn(
    direction: 1 | -1,
    frontCanvas: HTMLCanvasElement,
    backCanvas: HTMLCanvasElement,
    underLeftCanvas: HTMLCanvasElement,
    underRightCanvas: HTMLCanvasElement,
    onComplete: (dir: 1 | -1) => void,
  ): void {
    if (this.reducedMotion) {
      onComplete(direction);
      return;
    }

    this.turnDirection = direction;
    this.turnActive = true;
    this.turnDragging = false;
    this.onTurnComplete = onComplete;

    this.leftPageMat.map = this.createCanvasTexture(underLeftCanvas);
    this.leftPageMat.needsUpdate = true;
    this.rightPageMat.map = this.createCanvasTexture(underRightCanvas);
    this.rightPageMat.needsUpdate = true;

    this.turnFrontMat.map = this.createCanvasTexture(frontCanvas);
    this.turnFrontMat.needsUpdate = true;
    this.turnBackMat.map = this.createCanvasTexture(backCanvas);
    this.turnBackMat.needsUpdate = true;

    this.turnProgress = direction === 1 ? 0.0 : 1.0;
    this.turnTarget = direction === 1 ? 1.0 : 0.0;
    this.turnGroup.visible = true;
    this.deformTurningLeaf(this.turnProgress);
  }

  public setReadingTiltEnabled(enabled: boolean): void {
    this.readingTiltEnabled = enabled;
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

  public buildCanonShelf(
    books: BookEntity[],
    currentBookId: number,
    visitedByBook: Record<number, number[]>,
  ): void {
    // Clear existing meshes
    for (const item of this.canonBookMeshes) {
      item.mesh.geometry.dispose();
      item.mat.dispose();
      this.canonGroup.remove(item.mesh);
    }
    this.canonBookMeshes = [];

    const otBooks = books.filter((b) => b.testament === 'OT');
    const ntBooks = books.filter((b) => b.testament === 'NT');

    const placeTier = (tierBooks: BookEntity[], yOffset: number) => {
      const gap = 0.025;
      const widths = tierBooks.map((b) => 0.075 + Math.min(0.11, Math.sqrt(b.chapterCount) * 0.011));
      const totalW = widths.reduce((a, b) => a + b, 0) + gap * Math.max(0, tierBooks.length - 1);
      let cursorX = -totalW / 2;

      tierBooks.forEach((book, idx) => {
        const w = widths[idx];
        const h = 0.92 + Math.min(0.32, Math.log10(book.verseCount + 10) * 0.08);
        const d = 0.72;
        const isCurrent = book.id === currentBookId;
        const visitedCount = visitedByBook[book.id]?.length ?? 0;
        const visitedRatio = Math.min(1, visitedCount / Math.max(1, book.chapterCount));

        const baseColor = new THREE.Color(
          isCurrent
            ? this.palette.accent
            : visitedRatio > 0
              ? this.palette.goldLeaf
              : book.testament === 'OT'
                ? this.palette.cover
                : this.palette.surface,
        );
        if (!isCurrent && visitedRatio > 0 && visitedRatio < 1) {
          baseColor.lerp(new THREE.Color(this.palette.cover), 0.55);
        }

        const mat = new THREE.MeshStandardMaterial({
          color: baseColor,
          roughness: isCurrent ? 0.42 : 0.76,
          metalness: isCurrent ? 0.25 : 0.08,
        });
        const geom = new THREE.BoxGeometry(w, h, d);
        const mesh = new THREE.Mesh(geom, mat);
        const baseZ = isCurrent ? 0.26 : 0;
        mesh.position.set(cursorX + w / 2, yOffset + h / 2, baseZ);
        mesh.castShadow = true;
        mesh.receiveShadow = true;
        mesh.userData = { book };
        this.canonGroup.add(mesh);
        this.canonBookMeshes.push({ mesh, book, baseZ, targetZ: baseZ, mat });

        cursorX += w + gap;
      });
    };

    placeTier(otBooks, 0.24);
    placeTier(ntBooks, -1.28);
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
    this.motesMat.opacity = palette.theme === 'AMOLED_DARK' ? 0.0 : palette.isDark ? 0.18 : 0.22;

    this.keyLight.intensity = palette.isDark ? 0.95 : 1.28;
    this.fillLight.intensity = palette.isDark ? 0.72 : 1.02;
  }

  private updateCameraTargets(): void {
    const aspect = this.container.clientWidth / Math.max(1, this.container.clientHeight);
    if (this.mode === 'CODEX') {
      // Fit the 2-page spread comfortably across desktop and tablet/mobile viewports
      const baseZ = aspect < 1.0 ? 9.4 : aspect < 1.35 ? 6.9 : 5.65;
      this.camPosTarget.set(0, -0.22, baseZ);
      this.camLookTarget.set(0, -0.02, 0);
    } else if (this.mode === 'CANON') {
      const baseZ = aspect < 1.1 ? 8.2 : 6.4;
      this.camPosTarget.set(0, 0.2, baseZ);
      this.camLookTarget.set(0, 0.05, 0);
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

  private handleCanvasClick = (): void => {
    if (this.mode === 'CANON' && this.hoveredCanonBook) {
      this.onCanonSelect?.(this.hoveredCanonBook);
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
    if (!this.reducedMotion && this.motesMat.opacity > 0.01) {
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

    for (const tex of this.managedTextures) tex.dispose();
    this.managedTextures = [];
    this.renderer.dispose();
    this.renderer.domElement.remove();
  }
}
