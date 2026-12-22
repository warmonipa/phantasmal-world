import * as T from 'three';

// All drawing coordinates use a 120-unit reference square, scaled to 20 world units.
const COLORS = {
  blue: 0x93BCD2, cyan: 0x83C6CC, green: 0x91C6A5,
  amber: 0xD5B572, yellow: 0xD6B54C, purple: 0xC4AFD0,
  orange: 0xDFAA82, teal: 0x85C5B8, grey: 0xB9C0BD,
  unknown: 0xB5B9B5, warp: 0xA4B5D2,
};
const OUTLINE = 0x1A1D20;
export const logicSymbolDoorLift = 42;
const SCALE = 1 / 6;

function tone(hex, multiplier) {
  const channels = [16, 8, 0].map(shift =>
    Math.min(255, Math.round(((hex >> shift) & 255) * multiplier)));
  return (channels[0] << 16) | (channels[1] << 8) | channels[2];
}

function arc(cx, cy, radius, start = 0, end = 360, steps = 16) {
  return Array.from({ length: steps + 1 }, (_, index) => {
    const angle = (start + (end - start) * index / steps) * Math.PI / 180;
    return [cx + radius * Math.cos(angle), cy + radius * Math.sin(angle)];
  });
}

function polygon(points, holes = []) {
  const shape = new T.Shape();
  points.forEach(([x, y], index) => index
    ? shape.lineTo(x, y) : shape.moveTo(x, y));
  shape.closePath();
  for (const points of holes) {
    const hole = new T.Path();
    points.forEach(([x, y], index) => index
      ? hole.lineTo(x, y) : hole.moveTo(x, y));
    hole.closePath();
    shape.holes.push(hole);
  }
  return shape;
}

function strip(points, width) {
  const left = [], right = [];
  for (let index = 0; index < points.length; index++) {
    const normal = (from, to) => {
      const dx = to[0] - from[0], dy = to[1] - from[1];
      const length = Math.hypot(dx, dy) || 1;
      return [-dy / length, dx / length];
    };
    const previous = index ? normal(points[index - 1], points[index]) : null;
    const next = index + 1 < points.length
      ? normal(points[index], points[index + 1]) : null;
    let nx, ny, distance = width / 2;
    if (previous && next) {
      const sumX = previous[0] + next[0];
      const sumY = previous[1] + next[1];
      const sumLength = Math.hypot(sumX, sumY);
      if (sumLength > 0.001) {
        nx = sumX / sumLength;
        ny = sumY / sumLength;
        distance = Math.min(width, distance /
          Math.max(0.001, nx * next[0] + ny * next[1]));
      } else {
        [nx, ny] = next;
      }
    } else {
      [nx, ny] = previous || next;
    }
    left.push([points[index][0] + nx * distance,
      points[index][1] + ny * distance]);
    right.push([points[index][0] - nx * distance,
      points[index][1] - ny * distance]);
  }
  return [...left, ...right.reverse()];
}

export function createSymbolGeometry(symbol) {
  const buckets = new Map();
  let layer = 0;
  const lift = symbol === 'Door' ? logicSymbolDoorLift : 0;

  function append(shape, color, depth, z, outline = false) {
    const geometry = new T.ExtrudeGeometry(shape, {
      depth,
      bevelEnabled: true,
      bevelSize: outline ? 5 : 2,
      bevelThickness: outline ? 1 : 1.5,
      bevelSegments: 1,
      curveSegments: 8,
    });
    // ExtrudeGeometry is already non-indexed.
    geometry.translate(-60, -60, z);
    const key = `${color}:${outline}`;
    if (!buckets.has(key)) buckets.set(key, {
      color, outline, positions: [], normals: [],
    });
    const bucket = buckets.get(key);
    const positions = geometry.attributes.position.array;
    const normals = geometry.attributes.normal.array;
    for (let index = 0; index < positions.length; index += 3) {
      bucket.positions.push(
        positions[index] * SCALE,
        positions[index + 1] * SCALE + 12 + lift,
        positions[index + 2] * SCALE,
      );
      bucket.normals.push(normals[index], normals[index + 1], normals[index + 2]);
    }
    geometry.dispose();
  }

  function shape(points, color, options = {}) {
    const { holes = [], depth = 14, z = 0, outline = true } = options;
    const front = z + layer * 2;
    layer++;
    const face = polygon(points, holes);
    if (outline) append(face, OUTLINE, depth, front - depth - 1, true);
    append(face, color, depth - 2, front - depth + 2);
  }

  function path(points, color, width = 10, options = {}) {
    shape(strip(points, width), color, options);
  }

  function disc(cx, cy, radius, color, options = {}) {
    shape(arc(cx, cy, radius), color, options);
  }

  function rect(x0, y0, x1, y1, color, options = {}) {
    shape([[x0, y0], [x1, y0], [x1, y1], [x0, y1]], color, options);
  }

  function ring(cx, cy, outer, inner, color, options = {}) {
    shape(arc(cx, cy, outer), color, {
      ...options, holes: [arc(cx, cy, inner).reverse()],
    });
  }

  const C = COLORS;
  const light = color => tone(color, 1.22);
  const dark = color => tone(color, 0.46);
  const star = (cx, cy, outer, inner) =>
    Array.from({ length: 8 }, (_, index) => {
      const angle = (index * 45 + 90) * Math.PI / 180;
      const radius = index % 2 ? inner : outer;
      return [cx + radius * Math.cos(angle), cy + radius * Math.sin(angle)];
    });
  const cloud = (ox = 0, oy = 0, scale = 1) =>
    [[24, 40], [94, 40],
      ...arc(94, 54, 14, -90, 60, 6),
      ...arc(72, 70, 18, 20, 150, 8),
      ...arc(46, 68, 18, 40, 170, 8),
      ...arc(28, 54, 14, 100, 270, 6)]
      .map(([x, y]) => [60 + ox + (x - 60) * scale,
        60 + oy + (y - 60) * scale]);

  const draw = {
    Unknown() {
      disc(60, 60, 46, C.unknown);
      path([...arc(60, 74, 16, 160, -60, 10), [60, 48]],
        dark(C.unknown), 8, { outline: false });
      disc(60, 31, 5, dark(C.unknown), { outline: false });
    },
    Bulb() {
      shape([...arc(60, 72, 30, -50, 230), [46, 42], [74, 42]], C.amber);
      rect(45, 28, 75, 40, dark(C.amber), { outline: false });
      rect(49, 24, 71, 29, light(C.amber), { outline: false });
    },
    Speaker() {
      shape([[18, 48], [36, 48], [58, 30], [58, 90],
        [36, 72], [18, 72]], C.green);
      path(arc(62, 60, 18, -45, 45, 6), C.green, 7);
      path(arc(62, 60, 34, -45, 45, 8), C.green, 7);
    },
    Cloud() { shape(cloud(), C.purple); },
    Bolt() {
      shape([[46, 112], [100, 112], [70, 72], [104, 72],
        [30, 6], [52, 58], [18, 58]], C.yellow);
    },
    Wall() {
      rect(14, 24, 106, 96, C.grey);
      for (const y of [48, 72])
        rect(16, y - 1.5, 104, y + 1.5, dark(C.grey),
          { outline: false, depth: 4 });
      for (const [x, a, b] of [[60, 72, 94], [37, 49, 71],
        [83, 49, 71], [60, 26, 47]]) {
        rect(x - 1.5, a, x + 1.5, b, dark(C.grey),
          { outline: false, depth: 4 });
      }
    },
    Code() {
      path([[36, 86], [12, 60], [36, 34]], C.blue, 8);
      path([[84, 86], [108, 60], [84, 34]], C.blue, 8);
      path([[69, 94], [51, 26]], C.blue, 8);
    },
    CodeButton() {
      path([[34, 98], [10, 72], [34, 46]], C.blue, 8);
      path([[74, 98], [98, 72], [74, 46]], C.blue, 8);
      path([[61, 104], [47, 40]], C.blue, 8);
      disc(92, 30, 19, dark(C.blue), { depth: 14, z: 4 });
      disc(92, 30, 12, tone(C.blue, 1.12),
        { outline: false, depth: 14, z: 9 });
    },
    Chat() {
      shape([[14, 40], [34, 40], [28, 20], [54, 40],
        [106, 40], [106, 100], [14, 100]], C.blue);
      for (const x of [38, 60, 82])
        disc(x, 69, 5, dark(C.blue), { outline: false });
    },
    Hourglass() {
      shape([[36, 100], [84, 100], [62, 60], [84, 20],
        [36, 20], [58, 60]], C.blue);
      shape([[48, 32], [72, 32], [60, 51]], dark(C.blue),
        { outline: false, depth: 5 });
      rect(28, 102, 92, 111, light(C.blue));
      rect(28, 9, 92, 18, light(C.blue));
    },
    Music() {
      shape([
        ...arc(38, 30, 11, 0, -270, 12),
        [38, 98], [98, 108], [98, 40], [93, 40],
        ...arc(82, 40, 11, 0, -270, 12).slice(1),
        [82, 95], [49, 87],
      ], C.green);
    },
    Door() {
      rect(27, 12, 93, 106, C.cyan);
      rect(41, 22, 79, 91, dark(C.cyan),
        { outline: false, depth: 7 });
      disc(70, 54, 4, light(C.cyan), { outline: false });
    },
    Star() { shape(star(60, 60, 48, 10), C.amber); },
    Sparkle() {
      shape(star(50, 56, 40, 8), C.amber);
      shape(star(94, 96, 14, 4), C.amber);
    },
    Flame() {
      shape([[60, 110], [66, 92], [84, 74], [94, 50],
        [86, 26], [60, 12], [34, 26], [26, 50],
        [36, 70], [46, 62], [48, 84]], C.orange);
      shape([[60, 64], [72, 43], [60, 25], [49, 43]],
        light(C.orange), { outline: false, depth: 5 });
    },
    Picture() {
      rect(16, 24, 104, 96, light(C.amber));
      rect(24, 32, 96, 88, dark(C.amber),
        { outline: false, depth: 5 });
      shape([[25, 34], [49, 64], [64, 44], [72, 53],
        [95, 34]], C.amber, { outline: false, depth: 4 });
      disc(42, 74, 7, C.amber, { outline: false, depth: 4 });
    },
    Box() {
      rect(28, 26, 92, 92, C.blue, { depth: 58 });
      rect(30, 74, 90, 80, dark(C.blue),
        { outline: false, depth: 5 });
    },
    Trade() {
      path([[16, 76], [104, 76]], C.blue);
      path([[90, 90], [104, 76], [90, 62]], C.blue);
      path([[104, 44], [16, 44]], C.blue);
      path([[30, 58], [16, 44], [30, 30]], C.blue);
    },
    Warp() {
      path(arc(80, 24, 46, 180, 90, 10), C.warp);
      shape([[80, 88], [104, 70], [80, 52]], C.warp);
    },
    Radar() {
      for (const [outer, inner] of [[94, 79], [68, 53], [42, 27]]) {
        shape([...arc(20, 20, outer, 3, 87, 12),
          ...arc(20, 20, inner, 87, 3, 12)],
        C.teal);
      }
      disc(20, 20, 10, light(C.teal));
    },
    Plate() {
      rect(14, 17, 106, 32, C.blue, { depth: 52 });
      rect(18, 28, 102, 33, light(C.blue),
        { outline: false, depth: 5 });
      path([[60, 106], [60, 49]], C.blue);
      shape([[46, 64], [60, 46], [74, 64]], C.blue);
    },
    Crosshair() {
      ring(60, 60, 37, 25, C.blue);
      for (const ends of [
        [[60, 108], [60, 82]], [[60, 38], [60, 12]],
        [[12, 60], [38, 60]], [[82, 60], [108, 60]],
      ]) path(ends, C.blue);
      disc(60, 60, 5, light(C.blue));
    },
    Pin() {
      shape([...arc(60, 78, 30, -30, 210), [60, 10]], C.teal,
        { holes: [arc(60, 78, 10).reverse()] });
    },
    Map() {
      shape([[14, 96], [42, 108], [42, 24], [14, 12]], C.teal);
      shape([[42, 108], [78, 96], [78, 12], [42, 24]],
        light(C.teal), { outline: false });
      shape([[78, 96], [106, 108], [106, 24], [78, 12]],
        C.teal, { outline: false });
    },
    LightningCloud() {
      shape(cloud(0, 22, 0.8), C.amber);
      shape([[56, 46], [70, 46], [62, 32], [72, 32],
        [50, 6], [56, 22], [46, 22]], light(C.amber));
    },
    Camera() {
      rect(14, 34, 78, 80, C.teal);
      shape([[78, 50], [106, 34], [106, 80], [78, 64]], C.teal);
      for (const x of [30, 60]) {
        disc(x, 94, 11, C.teal);
        disc(x, 94, 5, dark(C.teal), { outline: false });
      }
      disc(44, 57, 12, dark(C.teal), { outline: false });
    },
    Menu() {
      for (const y of [84, 60, 36]) {
        path([[40, y], [104, y]], C.blue);
        disc(22, y, 5, C.blue);
      }
    },
    ServiceCounter() {
      shape(arc(60, 48, 27, 0, 180, 12), C.blue,
        { depth: 18, z: -6 });
      disc(60, 91, 14, light(C.blue), { depth: 18, z: -6 });
      rect(20, 12, 100, 44, C.blue, { depth: 30, z: 20 });
      rect(32, 19, 88, 36, dark(C.blue),
        { outline: false, depth: 5, z: 20 });
      rect(12, 44, 108, 54, tone(C.blue, 0.9),
        { depth: 38, z: 22 });
    },
    Burst() {
      for (let index = 0; index < 8; index++) {
        const angle = index * Math.PI / 4;
        path([[60 + 18 * Math.cos(angle), 60 + 18 * Math.sin(angle)],
          [60 + 46 * Math.cos(angle), 60 + 46 * Math.sin(angle)]], C.amber);
      }
      disc(60, 60, 8, C.amber);
    },
    Quicksand() {
      disc(60, 60, 44, C.orange);
      disc(60, 60, 31, light(C.orange), { outline: false });
      disc(60, 60, 20, C.orange, { outline: false });
      disc(60, 60, 10, dark(C.orange), { outline: false });
    },
    PushZone() {
      for (const x of [20, 50, 80])
        path([[x, 25], [x + 25, 60], [x, 95]], C.teal, 12);
    },
    Fireball() {
      shape([[73, 46], [43, 14], [53, 45], [17, 26],
        [48, 64], [27, 86], [73, 75]], C.orange);
      disc(78, 61, 24, light(C.orange));
    },
  };
  draw[symbol]();

  const geometry = new T.BufferGeometry();
  const positions = [], normals = [], materials = [];
  for (const bucket of buckets.values()) {
    const start = positions.length / 3;
    positions.push(...bucket.positions);
    normals.push(...bucket.normals);
    geometry.addGroup(start, bucket.positions.length / 3, materials.length);
    const material = new T.MeshLambertMaterial({
      color: bucket.color,
      flatShading: true,
      side: bucket.outline ? T.BackSide : T.FrontSide,
    });
    material.userData.logicSymbolShared = true;
    materials.push(material);
  }
  const pick = new T.BoxGeometry(20, 20, 20).toNonIndexed();
  pick.translate(0, 12 + lift, 0);
  const pickPositions = pick.attributes.position.array;
  const pickNormals = pick.attributes.normal.array;
  const start = positions.length / 3;
  positions.push(...pickPositions);
  normals.push(...pickNormals);
  geometry.addGroup(start, pickPositions.length / 3, materials.length);
  pick.dispose();
  const pickMaterial = new T.MeshBasicMaterial({
    transparent: true, opacity: 0, depthWrite: false,
  });
  pickMaterial.userData.logicSymbolShared = true;
  materials.push(pickMaterial);
  geometry.setAttribute('position', new T.Float32BufferAttribute(positions, 3));
  geometry.setAttribute('normal', new T.Float32BufferAttribute(normals, 3));
  geometry.computeBoundingBox();
  geometry.computeBoundingSphere();
  geometry.userData.logicSymbolShared = true;
  return { geometry, materials };
}

// The Camera and Sea Lily assets contain separated copies. Only thumbnail meshes
// use this view of their dominant connected spatial cluster.
export function createThumbnailClusterGeometry(source, distance = 28) {
  const position = source.getAttribute('position');
  const index = source.getIndex();
  const triangles = (index ? index.count : position.count) / 3;
  const roots = Array.from({ length: triangles }, (_, i) => i);
  const centers = [];
  const cells = new Map();
  const cellSize = distance;
  const vertex = i => index ? index.getX(i) : i;
  const find = i => {
    while (roots[i] !== i) {
      roots[i] = roots[roots[i]];
      i = roots[i];
    }
    return i;
  };
  const key = (x, y, z) => `${x},${y},${z}`;
  for (let triangle = 0; triangle < triangles; triangle++) {
    const indices = [0, 1, 2].map(k => vertex(triangle * 3 + k));
    const center = [0, 1, 2].map(axis =>
      indices.reduce((sum, i) => sum + [
        position.getX(i), position.getY(i), position.getZ(i),
      ][axis], 0) / 3);
    centers.push(center);
    const cell = center.map(value => Math.floor(value / cellSize));
    for (let x = -1; x <= 1; x++)
      for (let y = -1; y <= 1; y++)
        for (let z = -1; z <= 1; z++) {
          const nearby = cells.get(key(cell[0] + x, cell[1] + y,
            cell[2] + z)) || [];
          for (const other of nearby) {
            if (Math.hypot(...center.map((v, axis) =>
              v - centers[other][axis])) <= distance)
              roots[find(triangle)] = find(other);
          }
        }
    const ownKey = key(...cell);
    if (!cells.has(ownKey)) cells.set(ownKey, []);
    cells.get(ownKey).push(triangle);
  }
  const counts = new Map();
  for (let triangle = 0; triangle < triangles; triangle++) {
    const root = find(triangle);
    counts.set(root, (counts.get(root) || 0) + 1);
  }
  const winner = [...counts].sort((a, b) =>
    b[1] - a[1] || a[0] - b[0])[0][0];
  const result = source.clone();
  const selected = [];
  const groups = source.groups;
  for (let triangle = 0; triangle < triangles; triangle++) {
    if (find(triangle) !== winner) continue;
    const sourceOffset = triangle * 3;
    for (let k = 0; k < 3; k++) selected.push(vertex(sourceOffset + k));
  }
  result.clearGroups();
  // Rebuild groups in the order of selected triangles.
  let material = -1, runStart = 0;
  let outputOffset = 0;
  for (let triangle = 0; triangle < triangles; triangle++) {
    if (find(triangle) !== winner) continue;
    const sourceOffset = triangle * 3;
    const group = groups.find(g => sourceOffset >= g.start &&
      sourceOffset < g.start + g.count);
    const nextMaterial = group ? group.materialIndex : 0;
    if (nextMaterial !== material) {
      if (material !== -1)
        result.addGroup(runStart, outputOffset - runStart, material);
      runStart = outputOffset;
      material = nextMaterial;
    }
    outputOffset += 3;
  }
  if (material !== -1)
    result.addGroup(runStart, outputOffset - runStart, material);
  result.setIndex(selected);
  const bounds = new T.Box3().makeEmpty();
  for (const i of selected)
    bounds.expandByPoint(new T.Vector3(
      position.getX(i), position.getY(i), position.getZ(i)));
  result.boundingBox = bounds;
  result.boundingSphere = bounds.getBoundingSphere(new T.Sphere());
  result.userData.thumbnailClusterCount = counts.size;
  result.userData.thumbnailTriangleCount = selected.length / 3;
  return result;
}
