import * as THREE from 'three';
import {
  createBrowserFaceTexture,
  createBrushedRoughnessTexture,
  createCandidateTileTexture,
  createContactGlowTexture,
  createHealingHalfTexture,
  createHeroCoreFaceTexture,
  createNodeLabelTexture,
  createObjectLayerTexture,
  createResultsFaceTexture,
  createStepBlockTexture,
  createWorkspaceHeaderTexture,
} from './textures';

export interface ExecutionNodeHandle {
  group: THREE.Group;
  labelSprite: THREE.Sprite;
  tetherLine: THREE.Line;
  ringMat: THREE.MeshStandardMaterial;
  coreMat: THREE.MeshStandardMaterial;
  baseColor: THREE.Color;
  orbitAngle: number;
  orbitRadius: number;
  verticalOffset: number;
}

export interface AutomationCoreHandle {
  root: THREE.Group;
  chassisGroup: THREE.Group;
  edgeLightsMat: THREE.MeshStandardMaterial;
  heroCoreLayer: THREE.Group;
  browserLayer: THREE.Group;
  cursorMesh: THREE.Group;
  repoLayer: THREE.Group;
  repoTiles: THREE.Mesh[];
  healingLayer: THREE.Group;
  healHalfLeft: THREE.Group;
  healHalfRight: THREE.Group;
  healSeamMat: THREE.MeshStandardMaterial;
  sequenceLayer: THREE.Group;
  sequenceBlocks: THREE.Group[];
  resultsLayer: THREE.Group;
  glassFrontMat: THREE.MeshBasicMaterial;
  glassBackMat: THREE.MeshBasicMaterial;
  glassFrontMesh: THREE.Mesh;
  glassBackMesh: THREE.Mesh;
  nodesGroup: THREE.Group;
  nodes: ExecutionNodeHandle[];
  completionRingGroup: THREE.Group;
  completionRingMat: THREE.MeshStandardMaterial;
  particles: THREE.Points;
  contactGlowMat: THREE.MeshBasicMaterial;
  dispose: () => void;
}

function createRoundedRectShape(width: number, height: number, radius: number): THREE.Shape {
  const s = new THREE.Shape();
  const hw = width / 2;
  const hh = height / 2;
  const r = Math.min(radius, hw, hh);
  s.moveTo(-hw + r, -hh);
  s.lineTo(hw - r, -hh);
  s.quadraticCurveTo(hw, -hh, hw, -hh + r);
  s.lineTo(hw, hh - r);
  s.quadraticCurveTo(hw, hh, hw - r, hh);
  s.lineTo(-hw + r, hh);
  s.quadraticCurveTo(-hw, hh, -hw, hh - r);
  s.lineTo(-hw, -hh + r);
  s.quadraticCurveTo(-hw, -hh, -hw + r, -hh);
  return s;
}

function createRoundedRectHole(width: number, height: number, radius: number): THREE.Path {
  const p = new THREE.Path();
  const hw = width / 2;
  const hh = height / 2;
  const r = Math.min(radius, hw, hh);
  p.moveTo(-hw + r, -hh);
  p.lineTo(hw - r, -hh);
  p.quadraticCurveTo(hw, -hh, hw, -hh + r);
  p.lineTo(hw, hh - r);
  p.quadraticCurveTo(hw, hh, hw - r, hh);
  p.lineTo(-hw + r, hh);
  p.quadraticCurveTo(-hw, hh, -hw, hh - r);
  p.lineTo(-hw, -hh + r);
  p.quadraticCurveTo(-hw, -hh, -hw + r, -hh);
  return p;
}

export function buildAutomationCore(
  renderer: THREE.WebGLRenderer,
  _isSoftwareGl: boolean,
): AutomationCoreHandle {
  const maxAniso = renderer.capabilities.getMaxAnisotropy();
  const geometries: THREE.BufferGeometry[] = [];
  const materials: THREE.Material[] = [];
  const textures: THREE.Texture[] = [];

  const trackGeo = <T extends THREE.BufferGeometry>(g: T): T => {
    geometries.push(g);
    return g;
  };
  const trackMat = <T extends THREE.Material>(m: T): T => {
    materials.push(m);
    return m;
  };
  const trackTex = <T extends THREE.Texture>(t: T): T => {
    textures.push(t);
    return t;
  };

  // Procedural textures
  const brushedRoughTex = trackTex(createBrushedRoughnessTexture(maxAniso));
  const heroCoreTex = trackTex(createHeroCoreFaceTexture(maxAniso));
  const browserTex = trackTex(createBrowserFaceTexture(maxAniso));
  const objectLayerTex = trackTex(createObjectLayerTexture(maxAniso));
  const healLeftTex = trackTex(createHealingHalfTexture('left', maxAniso));
  const healRightTex = trackTex(createHealingHalfTexture('right', maxAniso));
  const resultsTex = trackTex(createResultsFaceTexture(maxAniso));
  const glowTex = trackTex(createContactGlowTexture());

  const root = new THREE.Group();

  // Machined dark obsidian-titanium chassis
  const chassisMat = trackMat(
    new THREE.MeshPhysicalMaterial({
      color: 0x1b2b33,
      metalness: 0.88,
      roughness: 0.24,
      roughnessMap: brushedRoughTex,
      clearcoat: 0.72,
      clearcoatRoughness: 0.16,
    }),
  );

  const titaniumTrimMat = trackMat(
    new THREE.MeshStandardMaterial({
      color: 0x5c7984,
      metalness: 0.9,
      roughness: 0.16,
    }),
  );

  const edgeLightsMat = trackMat(
    new THREE.MeshStandardMaterial({
      color: 0x0cc272,
      emissive: 0x10d67e,
      emissiveIntensity: 0.78,
      metalness: 0.25,
      roughness: 0.3,
    }),
  );

  // Subtle dark optical glass pane with zero hazy clearcoat mirror glare over UI faces
  const createGlassMat = () =>
    trackMat(
      new THREE.MeshBasicMaterial({
        color: 0x0d2b2e,
        transparent: true,
        opacity: 0.0,
        depthWrite: false,
      }),
    );

  const glassFrontMat = createGlassMat();
  const glassBackMat = createGlassMat();

  // 1. Outer Machined Beveled Chassis Frame
  const chassisGroup = new THREE.Group();
  const frameShape = createRoundedRectShape(2.96, 2.96, 0.42);
  frameShape.holes.push(createRoundedRectHole(2.44, 2.44, 0.28));
  const frameGeo = trackGeo(
    new THREE.ExtrudeGeometry(frameShape, {
      depth: 0.28,
      bevelEnabled: true,
      bevelThickness: 0.065,
      bevelSize: 0.065,
      bevelSegments: 4,
      curveSegments: 24,
    }),
  );
  frameGeo.center();
  const frameMesh = new THREE.Mesh(frameGeo, chassisMat);
  frameMesh.castShadow = true;
  frameMesh.receiveShadow = true;
  chassisGroup.add(frameMesh);

  // Inner glowing optical light guide rail
  const railShape = createRoundedRectShape(2.58, 2.58, 0.32);
  railShape.holes.push(createRoundedRectHole(2.46, 2.46, 0.27));
  const railGeo = trackGeo(
    new THREE.ExtrudeGeometry(railShape, {
      depth: 0.06,
      bevelEnabled: true,
      bevelThickness: 0.015,
      bevelSize: 0.012,
      bevelSegments: 2,
      curveSegments: 20,
    }),
  );
  railGeo.center();
  const railFront = new THREE.Mesh(railGeo, edgeLightsMat);
  railFront.position.z = 0.205;
  chassisGroup.add(railFront);
  const railBack = new THREE.Mesh(railGeo, edgeLightsMat);
  railBack.position.z = -0.205;
  chassisGroup.add(railBack);

  // 4 Machined corner titanium fasteners
  const pinGeo = trackGeo(new THREE.CylinderGeometry(0.085, 0.085, 0.48, 24));
  pinGeo.rotateX(Math.PI / 2);
  const ringGeo = trackGeo(new THREE.TorusGeometry(0.105, 0.014, 12, 24));
  const cornerOffset = 1.24;
  [
    [-cornerOffset, cornerOffset],
    [cornerOffset, cornerOffset],
    [-cornerOffset, -cornerOffset],
    [cornerOffset, -cornerOffset],
  ].forEach(([cx, cy]) => {
    const pin = new THREE.Mesh(pinGeo, titaniumTrimMat);
    pin.position.set(cx, cy, 0);
    chassisGroup.add(pin);
    const ringF = new THREE.Mesh(ringGeo, edgeLightsMat);
    ringF.position.set(cx, cy, 0.23);
    chassisGroup.add(ringF);
    const ringB = new THREE.Mesh(ringGeo, edgeLightsMat);
    ringB.position.set(cx, cy, -0.23);
    chassisGroup.add(ringB);
  });

  // Outer sleek dark-tinted optical glass plates
  const glassShape = createRoundedRectShape(2.42, 2.42, 0.26);
  const glassPlateGeo = trackGeo(
    new THREE.ExtrudeGeometry(glassShape, {
      depth: 0.03,
      bevelEnabled: true,
      bevelThickness: 0.012,
      bevelSize: 0.01,
      bevelSegments: 2,
      curveSegments: 20,
    }),
  );
  glassPlateGeo.center();

  const glassFrontMesh = new THREE.Mesh(glassPlateGeo, glassFrontMat);
  glassFrontMesh.position.z = 0.26;
  glassFrontMesh.renderOrder = 8;
  const glassBackMesh = new THREE.Mesh(glassPlateGeo, glassBackMat);
  glassBackMesh.position.z = -0.26;
  glassBackMesh.renderOrder = 7;

  root.add(chassisGroup);
  root.add(glassFrontMesh);
  root.add(glassBackMesh);

  const facePlaneGeo = trackGeo(new THREE.PlaneGeometry(2.38, 2.38));
  const plateBackGeo = trackGeo(new THREE.BoxGeometry(2.36, 2.36, 0.04));
  const plateBackMat = trackMat(
    new THREE.MeshStandardMaterial({
      color: 0x0b151a,
      metalness: 0.72,
      roughness: 0.34,
    }),
  );

  // 2. Hero & Chapter 5 Hub Layer — Iconic OpenAutomate OA Core Emblem (zero-glare OLED display)
  const heroCoreLayer = new THREE.Group();
  const heroMat = trackMat(
    new THREE.MeshBasicMaterial({
      map: heroCoreTex,
      toneMapped: false,
    }),
  );
  const heroPlane = new THREE.Mesh(facePlaneGeo, heroMat);
  heroPlane.position.z = 0.024;
  const heroBacking = new THREE.Mesh(plateBackGeo, plateBackMat);
  heroCoreLayer.add(heroPlane, heroBacking);
  root.add(heroCoreLayer);

  // 3. Chapter 1 — Browser Recorder Lens Plate + Floating 3D Pointer Cursor (zero-glare OLED display)
  const browserLayer = new THREE.Group();
  const browserMat = trackMat(
    new THREE.MeshBasicMaterial({
      map: browserTex,
      toneMapped: false,
    }),
  );
  const browserMesh = new THREE.Mesh(facePlaneGeo, browserMat);
  browserMesh.position.z = 0.024;
  const browserBack = new THREE.Mesh(plateBackGeo, plateBackMat);
  browserLayer.add(browserMesh, browserBack);

  // Floating 3D pointer cursor hovering over Checkout screen
  const cursorMesh = new THREE.Group();
  const arrowShape = new THREE.Shape();
  arrowShape.moveTo(0, 0);
  arrowShape.lineTo(0, -0.32);
  arrowShape.lineTo(0.085, -0.24);
  arrowShape.lineTo(0.15, -0.36);
  arrowShape.lineTo(0.21, -0.33);
  arrowShape.lineTo(0.145, -0.21);
  arrowShape.lineTo(0.25, -0.19);
  arrowShape.closePath();
  const arrowGeo = trackGeo(
    new THREE.ExtrudeGeometry(arrowShape, {
      depth: 0.036,
      bevelEnabled: true,
      bevelThickness: 0.008,
      bevelSize: 0.006,
      bevelSegments: 2,
    }),
  );
  const arrowMat = trackMat(
    new THREE.MeshStandardMaterial({
      color: 0xffffff,
      emissive: 0x10d67e,
      emissiveIntensity: 0.35,
      metalness: 0.2,
      roughness: 0.25,
    }),
  );
  cursorMesh.add(new THREE.Mesh(arrowGeo, arrowMat));
  cursorMesh.scale.setScalar(0.68);
  cursorMesh.position.set(0.56, -0.58, 0.14);
  cursorMesh.rotation.z = 0.08;
  browserLayer.add(cursorMesh);
  root.add(browserLayer);

  // 4. Chapter 2 — Web Spy / Object Spy Layer + 4 Floating Textured Priority Fallback Tiles
  const repoLayer = new THREE.Group();
  const repoPlateMat = trackMat(
    new THREE.MeshBasicMaterial({
      map: objectLayerTex,
      transparent: true,
      opacity: 0.98,
      toneMapped: false,
      side: THREE.DoubleSide,
    }),
  );
  repoLayer.add(new THREE.Mesh(facePlaneGeo, repoPlateMat));

  const repoTiles: THREE.Mesh[] = [];
  const candidateSpecs = [
    { p: '1', kind: 'TEST_ID', expr: 'username', accent: '#10D67E', edge: 0x10d67e, y: 0.365 },
    { p: '2', kind: 'CSS', expr: '#user-name', accent: '#00D4B5', edge: 0x00d4b5, y: 0.078 },
    { p: '3', kind: 'ROLE', expr: 'textbox', accent: '#35C9FF', edge: 0x35c9ff, y: -0.209 },
    { p: '4', kind: 'PLACEHLD', expr: '"Username"', accent: '#A855F7', edge: 0xa855f7, y: -0.496 },
  ];
  const candBlockGeo = trackGeo(
    new THREE.ExtrudeGeometry(createRoundedRectShape(1.06, 0.23, 0.045), {
      depth: 0.055,
      bevelEnabled: true,
      bevelThickness: 0.01,
      bevelSize: 0.008,
      bevelSegments: 2,
    }),
  );
  candBlockGeo.center();
  const candFaceGeo = trackGeo(new THREE.PlaneGeometry(1.05, 0.228));

  candidateSpecs.forEach((cfg) => {
    const bodyMat = trackMat(
      new THREE.MeshStandardMaterial({
        color: 0x0f2026,
        emissive: cfg.edge,
        emissiveIntensity: 0.14,
        metalness: 0.55,
        roughness: 0.26,
      }),
    );
    const tile = new THREE.Mesh(candBlockGeo, bodyMat);
    tile.position.set(0.49, cfg.y, 0.14);

    const tex = trackTex(
      createCandidateTileTexture(cfg.p, cfg.kind, cfg.expr, cfg.accent, maxAniso),
    );
    const faceMat = trackMat(
      new THREE.MeshBasicMaterial({
        map: tex,
        toneMapped: false,
      }),
    );
    const face = new THREE.Mesh(candFaceGeo, faceMat);
    face.position.z = 0.04;
    tile.add(face);

    repoLayer.add(tile);
    repoTiles.push(tile);
  });
  root.add(repoLayer);

  // 5. Chapter 3 — Clean Self-Healing Split Frame (two physical halves that separate & snap flush)
  const healingLayer = new THREE.Group();
  const halfPlaneGeo = trackGeo(new THREE.PlaneGeometry(1.18, 2.36));
  const halfBackGeo = trackGeo(new THREE.BoxGeometry(1.18, 2.36, 0.04));

  const healLeftMat = trackMat(
    new THREE.MeshBasicMaterial({
      map: healLeftTex,
      toneMapped: false,
      side: THREE.DoubleSide,
    }),
  );
  const healRightMat = trackMat(
    new THREE.MeshBasicMaterial({
      map: healRightTex,
      toneMapped: false,
      side: THREE.DoubleSide,
    }),
  );

  const healHalfLeft = new THREE.Group();
  const hlFront = new THREE.Mesh(halfPlaneGeo, healLeftMat);
  hlFront.position.z = 0.025;
  healHalfLeft.add(hlFront, new THREE.Mesh(halfBackGeo, plateBackMat));
  healHalfLeft.position.x = -0.59;

  const healHalfRight = new THREE.Group();
  const hrFront = new THREE.Mesh(halfPlaneGeo, healRightMat);
  hrFront.position.z = 0.025;
  healHalfRight.add(hrFront, new THREE.Mesh(halfBackGeo, plateBackMat));
  healHalfRight.position.x = 0.59;

  const healSeamGeo = trackGeo(new THREE.BoxGeometry(0.05, 2.24, 0.09));
  const healSeamMat = trackMat(
    new THREE.MeshStandardMaterial({
      color: 0x17e5a8,
      emissive: 0x17e5a8,
      emissiveIntensity: 2.2,
      transparent: true,
      opacity: 0,
      roughness: 0.1,
    }),
  );
  healingLayer.add(healHalfLeft, healHalfRight, new THREE.Mesh(healSeamGeo, healSeamMat));
  root.add(healingLayer);

  // 6. Chapter 4 — Visual Step Sequence (workspace header + 4 action-pill modular 3D step blocks)
  const sequenceLayer = new THREE.Group();
  const sequenceBlocks: THREE.Group[] = [];

  // Compact workspace header inspired by Test Projects catalog card
  const wsHeaderGeo = trackGeo(
    new THREE.ExtrudeGeometry(createRoundedRectShape(2.14, 0.27, 0.06), {
      depth: 0.08,
      bevelEnabled: true,
      bevelThickness: 0.012,
      bevelSize: 0.01,
      bevelSegments: 2,
    }),
  );
  wsHeaderGeo.center();
  const wsHeaderTex = trackTex(createWorkspaceHeaderTexture(maxAniso));
  const wsHeaderGroup = new THREE.Group();
  const wsHeaderBodyMat = trackMat(
    new THREE.MeshStandardMaterial({
      color: 0x101d23,
      metalness: 0.65,
      roughness: 0.26,
    }),
  );
  wsHeaderGroup.add(new THREE.Mesh(wsHeaderGeo, wsHeaderBodyMat));
  const wsHeaderFace = new THREE.Mesh(
    trackGeo(new THREE.PlaneGeometry(2.12, 0.265)),
    trackMat(
      new THREE.MeshBasicMaterial({
        map: wsHeaderTex,
        toneMapped: false,
      }),
    ),
  );
  wsHeaderFace.position.z = 0.055;
  wsHeaderGroup.add(wsHeaderFace);
  wsHeaderGroup.position.set(0, 1.0, 0.06);
  sequenceLayer.add(wsHeaderGroup);

  const stepSpecs = [
    {
      num: '1',
      action: 'OPEN_URL',
      title: 'Open Member Portal',
      sub: 'saucedemo.com',
      badgeBg: 'rgba(59, 130, 246, 0.18)',
      badgeFg: '#93C5FD',
      color: '#60A5FA',
    },
    {
      num: '2',
      action: 'SET_TEXT',
      title: 'Enter username',
      sub: 'txt_username',
      badgeBg: 'rgba(168, 85, 247, 0.18)',
      badgeFg: '#D8B4FE',
      color: '#C084FC',
    },
    {
      num: '3',
      action: 'CLICK',
      title: 'Submit sign-in',
      sub: 'btn_login',
      badgeBg: 'rgba(16, 214, 126, 0.18)',
      badgeFg: '#6EE7B7',
      color: '#10D67E',
    },
    {
      num: '4',
      action: 'VERIFY',
      title: 'Confirm dashboard',
      sub: 'banner_welcome',
      badgeBg: 'rgba(0, 212, 181, 0.18)',
      badgeFg: '#5EEAD4',
      color: '#00D4B5',
    },
  ];

  const blockGeo = trackGeo(
    new THREE.ExtrudeGeometry(createRoundedRectShape(2.14, 0.4, 0.08), {
      depth: 0.12,
      bevelEnabled: true,
      bevelThickness: 0.015,
      bevelSize: 0.014,
      bevelSegments: 2,
    }),
  );
  blockGeo.center();
  const stepFaceGeo = trackGeo(new THREE.PlaneGeometry(2.12, 0.42));

  stepSpecs.forEach((spec, i) => {
    const bGroup = new THREE.Group();
    const bMat = trackMat(
      new THREE.MeshStandardMaterial({
        color: 0x13242b,
        metalness: 0.65,
        roughness: 0.28,
      }),
    );
    bGroup.add(new THREE.Mesh(blockGeo, bMat));

    const labelTex = trackTex(
      createStepBlockTexture(
        spec.num,
        spec.action,
        spec.title,
        spec.sub,
        spec.badgeBg,
        spec.badgeFg,
        spec.color,
        maxAniso,
      ),
    );
    const faceMat = trackMat(
      new THREE.MeshBasicMaterial({
        map: labelTex,
        toneMapped: false,
      }),
    );
    const faceMesh = new THREE.Mesh(stepFaceGeo, faceMat);
    faceMesh.position.z = 0.078;
    bGroup.add(faceMesh);

    bGroup.position.set(0, 0.56 - i * 0.49, 0);
    sequenceLayer.add(bGroup);
    sequenceBlocks.push(bGroup);
  });

  // Glowing side rails linking the workspace header & 4 modular step blocks
  const railRodGeo = trackGeo(new THREE.CylinderGeometry(0.018, 0.018, 2.08, 12));
  [-0.86, 0.86].forEach((rx) => {
    const rod = new THREE.Mesh(railRodGeo, edgeLightsMat);
    rod.position.set(rx, -0.02, -0.03);
    sequenceLayer.add(rod);
  });
  root.add(sequenceLayer);

  // 7. Chapter 6 — Unobstructed Results & Evidence Plate (-Z back face, zero-glare OLED display)
  const resultsLayer = new THREE.Group();
  const resultsMat = trackMat(
    new THREE.MeshBasicMaterial({
      map: resultsTex,
      toneMapped: false,
    }),
  );
  const resultsMesh = new THREE.Mesh(facePlaneGeo, resultsMat);
  resultsMesh.rotation.y = Math.PI;
  resultsMesh.position.z = -0.025;
  resultsLayer.add(resultsMesh, new THREE.Mesh(plateBackGeo, plateBackMat));
  root.add(resultsLayer);

  // 8. Chapter 5 — Three Orbiting Execution Nodes (kept safely inside frame with floating labels!)
  const nodesGroup = new THREE.Group();
  const nodeSpecs = [
    {
      label: 'Local Workspace',
      hexStr: '#10D67E',
      color: 0x10d67e,
      angle: 0.35,
      radius: 2.15,
      y: 0.92,
    },
    {
      label: 'Team Grid',
      hexStr: '#00D4B5',
      color: 0x00d4b5,
      angle: 2.55,
      radius: 2.18,
      y: 0.05,
    },
    {
      label: 'Personal Agent',
      hexStr: '#5C9EFF',
      color: 0x5c9eff,
      angle: 4.55,
      radius: 2.15,
      y: -0.88,
    },
  ];

  const nodeBodyGeo = trackGeo(new THREE.OctahedronGeometry(0.28, 1));
  const nodeHaloGeo = trackGeo(new THREE.TorusGeometry(0.41, 0.025, 14, 42));
  const nodeCoreGeo = trackGeo(new THREE.SphereGeometry(0.145, 20, 20));

  const nodes: ExecutionNodeHandle[] = nodeSpecs.map((spec) => {
    const g = new THREE.Group();
    const baseColor = new THREE.Color(spec.color);

    const shellMat = trackMat(
      new THREE.MeshPhysicalMaterial({
        color: spec.color,
        emissive: spec.color,
        emissiveIntensity: 0.25,
        metalness: 0.65,
        roughness: 0.2,
        clearcoat: 0.95,
      }),
    );
    g.add(new THREE.Mesh(nodeBodyGeo, shellMat));

    const ringMat = trackMat(
      new THREE.MeshStandardMaterial({
        color: spec.color,
        emissive: spec.color,
        emissiveIntensity: 1.9,
        metalness: 0.2,
        roughness: 0.15,
      }),
    );
    const halo = new THREE.Mesh(nodeHaloGeo, ringMat);
    halo.rotation.x = Math.PI * 0.32;
    g.add(halo);

    const coreMat = trackMat(
      new THREE.MeshStandardMaterial({
        color: 0xffffff,
        emissive: spec.color,
        emissiveIntensity: 2.2,
        roughness: 0.1,
      }),
    );
    g.add(new THREE.Mesh(nodeCoreGeo, coreMat));
    g.scale.setScalar(0.001);
    nodesGroup.add(g);

    // Camera-facing crisp label pill directly below each orbiting node
    const spriteTex = trackTex(createNodeLabelTexture(spec.label, spec.hexStr, maxAniso));
    const spriteMat = trackMat(
      new THREE.SpriteMaterial({
        map: spriteTex,
        transparent: true,
        opacity: 0,
        depthTest: false,
      }),
    );
    const labelSprite = new THREE.Sprite(spriteMat);
    labelSprite.scale.set(1.56, 0.39, 1);
    labelSprite.renderOrder = 12;
    nodesGroup.add(labelSprite);

    const lineGeo = trackGeo(
      new THREE.BufferGeometry().setFromPoints([
        new THREE.Vector3(0, 0, 0),
        new THREE.Vector3(1, 0, 0),
      ]),
    );
    const lineMat = trackMat(
      new THREE.LineBasicMaterial({
        color: spec.color,
        transparent: true,
        opacity: 0,
      }),
    );
    const tetherLine = new THREE.Line(lineGeo, lineMat);
    nodesGroup.add(tetherLine);

    return {
      group: g,
      labelSprite,
      tetherLine,
      ringMat,
      coreMat,
      baseColor,
      orbitAngle: spec.angle,
      orbitRadius: spec.radius,
      verticalOffset: spec.y,
    };
  });
  root.add(nodesGroup);

  // 9. Chapter 6 — Precision Emerald Completion Ring Gyroscope
  const completionRingGroup = new THREE.Group();
  const compTorusGeo = trackGeo(new THREE.TorusGeometry(2.2, 0.04, 18, 84));
  const completionRingMat = trackMat(
    new THREE.MeshStandardMaterial({
      color: 0x0ac474,
      emissive: 0x10d67e,
      emissiveIntensity: 0.85,
      metalness: 0.35,
      roughness: 0.24,
      transparent: true,
      opacity: 0,
    }),
  );
  completionRingGroup.add(new THREE.Mesh(compTorusGeo, completionRingMat));
  const compInnerGeo = trackGeo(new THREE.TorusGeometry(1.98, 0.014, 12, 72));
  const compRingInner = new THREE.Mesh(compInnerGeo, completionRingMat);
  compRingInner.rotation.x = Math.PI * 0.06;
  completionRingGroup.add(compRingInner);

  const tickGeo = trackGeo(new THREE.BoxGeometry(0.03, 0.12, 0.03));
  for (let i = 0; i < 12; i++) {
    const a = (i / 12) * Math.PI * 2;
    const tick = new THREE.Mesh(tickGeo, completionRingMat);
    tick.position.set(Math.cos(a) * 2.09, Math.sin(a) * 2.09, 0);
    tick.rotation.z = a + Math.PI / 2;
    completionRingGroup.add(tick);
  }
  completionRingGroup.scale.setScalar(0.84);
  root.add(completionRingGroup);

  // 10. Ambient subtle orbital dust motes
  const particleCount = 110;
  const positions = new Float32Array(particleCount * 3);
  for (let i = 0; i < particleCount; i++) {
    const r = 2.6 + Math.random() * 4.2;
    const theta = Math.random() * Math.PI * 2;
    const phi = Math.acos(2 * Math.random() - 1);
    positions[i * 3] = r * Math.sin(phi) * Math.cos(theta);
    positions[i * 3 + 1] = r * Math.cos(phi) * 0.72;
    positions[i * 3 + 2] = r * Math.sin(phi) * Math.sin(theta);
  }
  const particleGeo = trackGeo(new THREE.BufferGeometry());
  particleGeo.setAttribute('position', new THREE.BufferAttribute(positions, 3));
  const particleMat = trackMat(
    new THREE.PointsMaterial({
      color: 0x00d4b5,
      size: 0.036,
      transparent: true,
      opacity: 0.42,
      depthWrite: false,
      sizeAttenuation: true,
    }),
  );
  const particles = new THREE.Points(particleGeo, particleMat);
  root.add(particles);

  // 11. Contact glow disc underneath floating prism
  const contactPlaneGeo = trackGeo(new THREE.PlaneGeometry(5.6, 5.6));
  contactPlaneGeo.rotateX(-Math.PI / 2);
  const contactGlowMat = trackMat(
    new THREE.MeshBasicMaterial({
      map: glowTex,
      color: 0x10d67e,
      transparent: true,
      opacity: 0.24,
      depthWrite: false,
    }),
  );
  const contactPlane = new THREE.Mesh(contactPlaneGeo, contactGlowMat);
  contactPlane.position.y = -2.18;
  root.add(contactPlane);

  const dispose = () => {
    geometries.forEach((g) => g.dispose());
    materials.forEach((m) => m.dispose());
    textures.forEach((t) => t.dispose());
  };

  return {
    root,
    chassisGroup,
    edgeLightsMat,
    heroCoreLayer,
    browserLayer,
    cursorMesh,
    repoLayer,
    repoTiles,
    healingLayer,
    healHalfLeft,
    healHalfRight,
    healSeamMat,
    sequenceLayer,
    sequenceBlocks,
    resultsLayer,
    glassFrontMat,
    glassBackMat,
    glassFrontMesh,
    glassBackMesh,
    nodesGroup,
    nodes,
    completionRingGroup,
    completionRingMat,
    particles,
    contactGlowMat,
    dispose,
  };
}
