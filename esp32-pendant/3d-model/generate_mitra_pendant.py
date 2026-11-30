"""
Mitra Smriti AI — 3D Printable & Hackathon Showcase Wearable Pendant Generator
Produces watertight 3D-printable STL files, multi-material GLB showcase models
(assembled + exploded internal-components view), and a 4-view preview render.
"""

from pathlib import Path
import math
import numpy as np
import trimesh
from trimesh.creation import box, cylinder
from trimesh.transformations import rotation_matrix

OUT_DIR = Path(__file__).resolve().parent


# ---------------------------------------------------------------------------
# 1. Faceted Polyhedral Heart Loft Helper (Zero curves — pure sharp edges)
# ---------------------------------------------------------------------------
HEART_PTS = np.array([
    [0.0, -49.0],    # 0: Razor bottom point
    [-30.0, -18.0],  # 1: Lower-left cheek corner
    [-48.0, 10.0],   # 2: Left outer wing vertex
    [-30.0, 41.0],   # 3: Upper-left shoulder peak
    [-11.5, 28.5],   # 4: Left top valley
    [0.0, 39.5],     # 5: Top central triangular mic apex
    [11.5, 28.5],    # 6: Right top valley
    [30.0, 41.0],    # 7: Upper-right shoulder peak
    [48.0, 10.0],    # 8: Right outer wing vertex
    [30.0, -18.0],   # 9: Lower-right cheek corner
], dtype=float)


def build_faceted_heart_loft(layers):
    """Build a watertight faceted polyhedral solid by lofting HEART_PTS across Z layers."""
    n = len(HEART_PTS)
    verts = []
    faces = []

    for z, scale_xy, off_y in layers:
        ring = HEART_PTS.copy() * scale_xy
        ring[:, 1] += off_y
        for x, y in ring:
            verts.append([x, y, z])

    verts = np.array(verts, dtype=float)

    # Bottom cap
    cx0, cy0 = HEART_PTS.mean(axis=0) * layers[0][1]
    cy0 += layers[0][2]
    bot_center_idx = len(verts)
    verts = np.vstack([verts, [[cx0, cy0, layers[0][0]]]])
    for i in range(n):
        j = (i + 1) % n
        faces.append([bot_center_idx, i, j])

    # Sidewalls
    num_layers = len(layers)
    for l_idx in range(num_layers - 1):
        base_a = l_idx * n
        base_b = (l_idx + 1) * n
        for i in range(n):
            j = (i + 1) % n
            a0, a1 = base_a + i, base_a + j
            b0, b1 = base_b + i, base_b + j
            faces.append([a0, b0, b1])
            faces.append([a0, b1, a1])

    # Top cap
    top_base = (num_layers - 1) * n
    cxt, cyt = HEART_PTS.mean(axis=0) * layers[-1][1]
    cyt += layers[-1][2]
    top_center_idx = len(verts)
    verts = np.vstack([verts, [[cxt, cyt, layers[-1][0]]]])
    for i in range(n):
        j = (i + 1) % n
        faces.append([top_center_idx, top_base + j, top_base + i])

    mesh = trimesh.Trimesh(vertices=verts, faces=np.array(faces, dtype=int), process=True)
    trimesh.repair.fix_normals(mesh)
    return mesh


def make_faceted_ring(r_outer, r_inner, height, sides=12, z_center=0.0):
    outer = cylinder(radius=r_outer, height=height, sections=sides)
    inner = cylinder(radius=r_inner, height=height + 1.0, sections=sides)
    ring = outer.difference(inner, engine="manifold")
    ring.apply_translation([0.0, 0.0, z_center])
    return ring


def make_prism_from_2d(pts_2d, z_min, z_max):
    n = len(pts_2d)
    verts = []
    for x, y in pts_2d:
        verts.append([x, y, z_min])
    for x, y in pts_2d:
        verts.append([x, y, z_max])
    cx, cy = np.mean(pts_2d, axis=0)
    verts.append([cx, cy, z_min])
    verts.append([cx, cy, z_max])
    c_bot = 2 * n
    c_top = 2 * n + 1
    faces = []
    for i in range(n):
        j = (i + 1) % n
        faces.append([c_bot, j, i])
        faces.append([c_top, n + i, n + j])
        faces.append([i, j, n + j])
        faces.append([i, n + j, n + i])
    m = trimesh.Trimesh(vertices=np.array(verts), faces=np.array(faces), process=True)
    trimesh.repair.fix_normals(m)
    return m


def bool_union(meshes):
    acc = meshes[0].copy()
    for m in meshes[1:]:
        acc = acc.union(m, engine="manifold")
    return acc


def bool_diff(base, cutters):
    acc = base.copy()
    for c in cutters:
        acc = acc.difference(c, engine="manifold")
    return acc


# ---------------------------------------------------------------------------
# 2. Build Shell, Speaker Grilles, Top Mic Port, Arc Reactor & Internal Cavity
# ---------------------------------------------------------------------------
def build_pendant_geometry():
    # Outer faceted heart armor body (Z = 0 .. 26.5 mm)
    outer_layers = [
        (0.0, 0.96, 0.0),    # Back chamfer start
        (2.4, 1.00, 0.0),    # Back outer perimeter
        (17.0, 1.00, 0.0),   # Mid vertical armor wall
        (22.5, 0.88, -0.4),  # Sharp 45-deg armored front bevel
        (26.5, 0.72, -0.8),  # Front raised armor face
    ]
    outer_solid = build_faceted_heart_loft(outer_layers)

    # Inner hollow cavity (~2.8 mm wall thickness)
    cavity_layers = [
        (2.6, 0.90, 0.0),
        (15.5, 0.90, 0.0),
        (20.5, 0.78, -0.4),
        (23.5, 0.64, -0.8),
    ]
    cavity_solid = build_faceted_heart_loft(cavity_layers)

    # Split into Front Shell (Z >= 4.0) and Back Cover (Z <= 4.0)
    front_cutter_back = box([140, 140, 20])
    front_cutter_back.apply_translation([0, 0, -6.0])

    back_cutter_front = box([140, 140, 50])
    back_cutter_front.apply_translation([0, 0, 29.0])

    shell_hollow = outer_solid.difference(cavity_solid, engine="manifold")
    front_shell = shell_hollow.difference(front_cutter_back, engine="manifold")
    back_cover = shell_hollow.difference(back_cutter_front, engine="manifold")

    # Alignment lip on Back Cover
    lip_outer = build_faceted_heart_loft([(3.6, 0.895, 0.0), (6.0, 0.895, 0.0)])
    lip_inner = build_faceted_heart_loft([(3.4, 0.855, 0.0), (6.2, 0.855, 0.0)])
    back_lip = lip_outer.difference(lip_inner, engine="manifold")
    back_cover = back_cover.union(back_lip, engine="manifold")

    # ── Front Arc-Reactor Camera Turret at (0, +4, Z=26.5) ─────────────────
    cam_cx, cam_cy = 0.0, 4.0

    # Metallic silver Arc Reactor hardware (separate accent part for GLB/preview + unioned for STL)
    outer_bezel = make_faceted_ring(19.2, 14.6, 2.6, sides=12, z_center=26.7)
    outer_bezel.apply_translation([cam_cx, cam_cy, 0.0])

    inner_collar = make_faceted_ring(9.0, 4.8, 3.2, sides=12, z_center=26.9)
    inner_collar.apply_translation([cam_cx, cam_cy, 0.0])

    coil_ribs = []
    for k in range(10):
        ang = k * (2.0 * math.pi / 10.0)
        rib = box([6.6, 1.95, 2.3])
        rib.apply_translation([11.9, 0.0, 26.85])
        rib.apply_transform(rotation_matrix(ang, [0, 0, 1]))
        rib.apply_translation([cam_cx, cam_cy, 0.0])
        coil_ribs.append(rib)

    arc_metal_trim = bool_union([outer_bezel, inner_collar] + coil_ribs)

    # Tactile diamond SOS button bezel on lower front face (0, -24.5)
    sos_pts = np.array([[0, -18], [-6.5, -24.5], [0, -31], [6.5, -24.5]])
    sos_bezel = make_prism_from_2d(sos_pts, 25.4, 27.6)

    # Lanyard strap lugs on upper outer wings
    lanyard_lugs = []
    lanyard_holes = []
    for sx in (-1.0, 1.0):
        lx = sx * 40.5
        ly = 27.0
        lug = box([9.0, 11.5, 8.0])
        lug.apply_transform(rotation_matrix(sx * math.radians(32), [0, 0, 1]))
        lug.apply_translation([lx, ly, 11.5])
        lanyard_lugs.append(lug)

        hole = box([4.6, 7.2, 14.0])
        hole.apply_transform(rotation_matrix(sx * math.radians(32), [0, 0, 1]))
        hole.apply_translation([lx + sx * 1.1, ly + 0.5, 11.5])
        lanyard_holes.append(hole)

    # Top central triangular microphone collar on apex (0, +39.5)
    mic_bezel_pts = np.array([[-5.8, 32.5], [0.0, 41.5], [5.8, 32.5]])
    mic_bezel = make_prism_from_2d(mic_bezel_pts, 8.0, 19.0)

    # Front shell body before cuts (keep arc_metal_trim also carved so camera bore passes cleanly)
    front_shell_raw = bool_union([front_shell, sos_bezel, mic_bezel] + lanyard_lugs)

    # ── Cutouts on Front Shell ─────────────────────────────────────────────
    cutters = []

    # 1. Central camera bore through front plate & collar (Ø 9.4 mm)
    cam_bore = cylinder(radius=4.7, height=18.0, sections=24)
    cam_bore.apply_translation([cam_cx, cam_cy, 23.0])
    cutters.append(cam_bore)

    # 2. Arc-reactor recessed groove channel (R=8.9..14.7)
    reactor_groove = make_faceted_ring(14.7, 8.9, 2.2, sides=24, z_center=25.6)
    reactor_groove.apply_translation([cam_cx, cam_cy, 0.0])
    cutters.append(reactor_groove)

    # 3. Bold Laptop-Style Speaker Grille Slots on Left & Right upper slopes!
    #    Each upper bevel has 5 crisp parallel slits cutting through both upper wall & top bevel
    for sx in (-1.0, 1.0):
        # Upper-inner bevel edge: from (sx*28.5, 39.5) down to (sx*13.0, 29.5) — faces UP toward elder!
        q1 = np.array([sx * 28.0, 39.2])
        q2 = np.array([sx * 13.5, 29.8])
        q_tan = q2 - q1
        q_ang = math.atan2(q_tan[1], q_tan[0])
        for i in range(5):
            t = 0.14 + i * 0.18
            pos = q1 * (1.0 - t) + q2 * t
            slot = box([1.55, 13.5, 7.6])
            slot.apply_transform(rotation_matrix(q_ang, [0, 0, 1]))
            slot.apply_translation([pos[0], pos[1], 14.2])
            cutters.append(slot)

        # Upper-outer shoulder edge: 4 extra slots along (sx*46, 13) -> (sx*32, 37)
        p1 = np.array([sx * 44.5, 15.5])
        p2 = np.array([sx * 33.0, 35.5])
        p_tan = p2 - p1
        p_ang = math.atan2(p_tan[1], p_tan[0])
        for i in range(4):
            t = 0.22 + i * 0.20
            pos = p1 * (1.0 - t) + p2 * t
            slot_out = box([1.55, 12.5, 7.2])
            slot_out.apply_transform(rotation_matrix(p_ang, [0, 0, 1]))
            slot_out.apply_translation([pos[0], pos[1], 14.0])
            cutters.append(slot_out)

    # 4. Single Microphone Acoustic Opening on Top Triangular Apex (0, +39.5, Z=13.5)
    mic_hole = cylinder(radius=2.1, height=18.0, sections=16)
    mic_hole.apply_transform(rotation_matrix(math.radians(90), [1, 0, 0]))
    mic_hole.apply_translation([0.0, 36.5, 13.5])
    cutters.append(mic_hole)

    # Top chamfered cone recess around the mic hole so it's unmistakable from above
    mic_chamfer = cylinder(radius=3.6, height=4.0, sections=6)
    mic_chamfer.apply_transform(rotation_matrix(math.radians(90), [1, 0, 0]))
    mic_chamfer.apply_translation([0.0, 40.5, 13.5])
    cutters.append(mic_chamfer)

    # 5. Armor V-panel engraved seam lines
    for sx in (-1.0, 1.0):
        groove = box([1.2, 23.0, 1.8])
        groove.apply_transform(rotation_matrix(sx * math.radians(-26), [0, 0, 1]))
        groove.apply_translation([sx * 22.0, 20.0, 25.0])
        cutters.append(groove)

        groove_low = box([1.2, 22.0, 1.8])
        groove_low.apply_transform(rotation_matrix(sx * math.radians(38), [0, 0, 1]))
        groove_low.apply_translation([sx * 16.0, -14.0, 25.0])
        cutters.append(groove_low)

    # 6. Lower-right USB charging/programming port slot
    usb_cut = box([11.0, 10.0, 5.5])
    usb_cut.apply_transform(rotation_matrix(math.radians(46), [0, 0, 1]))
    usb_cut.apply_translation([19.0, -29.0, 8.2])
    cutters.append(usb_cut)

    # 7. Lanyard loop strap cutouts
    cutters.extend(lanyard_holes)

    front_shell_body = bool_diff(front_shell_raw, cutters)
    arc_metal_trim = arc_metal_trim.difference(cam_bore, engine="manifold")
    front_shell_printable = bool_union([front_shell_body, arc_metal_trim])

    # Cut matching USB slot + 4 screw holes on Back Cover
    back_cutters = [usb_cut]
    screw_coords = [(-29.0, 12.0), (29.0, 12.0), (-15.0, -22.0), (15.0, -22.0)]
    for sx, sy in screw_coords:
        sh = cylinder(radius=1.2, height=8.0, sections=12)
        sh.apply_translation([sx, sy, 2.0])
        back_cutters.append(sh)
    back_cover = bool_diff(back_cover, back_cutters)

    # Internal M2 screw bosses inside Front Shell
    standoffs = []
    for sx, sy in screw_coords:
        post = cylinder(radius=2.6, height=13.0, sections=12)
        post.apply_translation([sx, sy, 10.5])
        hole = cylinder(radius=1.0, height=10.0, sections=10)
        hole.apply_translation([sx, sy, 8.5])
        standoffs.append(post.difference(hole, engine="manifold"))
    front_shell_printable = bool_union([front_shell_printable] + standoffs)
    front_shell_body = bool_union([front_shell_body] + standoffs)

    # ── Showcase Accents & Internal Components ──────────────────────────────
    # Glowing cyan Arc Reactor ring (sits cleanly visible at Z=25.7..27.4 between ribs)
    cyan_ring = make_faceted_ring(14.5, 9.1, 1.7, sides=24, z_center=26.55)
    cyan_ring.apply_translation([cam_cx, cam_cy, 0.0])
    # Carve out the radial coil ribs from cyan_ring so there is zero Z-fighting
    cyan_ring = bool_diff(cyan_ring, coil_ribs)

    # Dark camera lens glass inside center bore
    cam_lens = cylinder(radius=4.3, height=3.2, sections=24)
    cam_lens.apply_translation([cam_cx, cam_cy, 25.4])

    # Tactile Crimson Diamond SOS Button Cap
    sos_cap = make_prism_from_2d(
        np.array([[0, -19.2], [-5.2, -24.5], [0, -29.8], [5.2, -24.5]]), 26.5, 28.4
    )

    # Internal Electronics Footprint Models (accurate real-world mm)
    pcb_cam = box([20.0, 20.0, 4.5])
    pcb_cam.apply_translation([cam_cx, cam_cy, 20.0])

    pcb_mic = cylinder(radius=7.0, height=2.5, sections=20)
    pcb_mic.apply_translation([0.0, 29.0, 13.2])

    pcb_spk_l = box([16.0, 11.0, 5.0])
    pcb_spk_l.apply_transform(rotation_matrix(math.radians(58), [0, 0, 1]))
    pcb_spk_l.apply_translation([-29.5, 22.5, 13.5])

    pcb_spk_r = box([16.0, 11.0, 5.0])
    pcb_spk_r.apply_transform(rotation_matrix(math.radians(-58), [0, 0, 1]))
    pcb_spk_r.apply_translation([29.5, 22.5, 13.5])

    pcb_amp = box([19.0, 18.0, 3.0])
    pcb_amp.apply_translation([-21.0, 5.0, 12.0])

    pcb_mpu = box([21.0, 16.0, 2.8])
    pcb_mpu.apply_translation([-16.5, -13.5, 11.5])

    pcb_gps = box([23.0, 26.0, 6.5])
    pcb_gps.apply_translation([22.0, 9.0, 11.0])

    pcb_esp32 = box([28.0, 50.0, 8.0])
    pcb_esp32.apply_translation([0.0, -4.5, 8.5])

    return {
        "front_shell_printable": front_shell_printable,
        "front_shell_body": front_shell_body,
        "arc_metal_trim": arc_metal_trim,
        "back_cover": back_cover,
        "cyan_ring": cyan_ring,
        "cam_lens": cam_lens,
        "sos_cap": sos_cap,
        "pcb_cam": pcb_cam,
        "pcb_mic": pcb_mic,
        "pcb_spk_l": pcb_spk_l,
        "pcb_spk_r": pcb_spk_r,
        "pcb_amp": pcb_amp,
        "pcb_mpu": pcb_mpu,
        "pcb_gps": pcb_gps,
        "pcb_esp32": pcb_esp32,
    }


def paint_mesh(mesh, rgba):
    m = mesh.copy()
    colors = np.tile(np.array(rgba, dtype=np.uint8), (len(m.faces), 1))
    m.visual.face_colors = colors
    return m


# ---------------------------------------------------------------------------
# 3. Single-Z-Sorted 4-Panel Preview Renderer
# ---------------------------------------------------------------------------
def render_4panel_preview(parts, png_path):
    import matplotlib
    matplotlib.use("Agg")
    import matplotlib.pyplot as plt
    from mpl_toolkits.mplot3d.art3d import Poly3DCollection

    fig = plt.figure(figsize=(15, 12), facecolor="#0A0F1A")
    panels = [
        ("1. Front Armor & Arc-Reactor Camera", 86, -90, False, 0.44),
        ("2. Top-Front 3/4: Speaker Slots + Mic Apex", 34, 62, False, 0.48),
        ("3. Direct Top View: Dual Speaker Grilles & Mic Port", 14, 90, False, 0.46),
        ("4. Exploded Internal Engineering Layout", 20, -48, True, 0.54),
    ]

    light_dir = np.array([0.35, 0.45, 0.82])
    light_dir /= np.linalg.norm(light_dir)

    for idx, (title, elev, azim, exploded, span_k) in enumerate(panels, start=1):
        ax = fig.add_subplot(2, 2, idx, projection="3d", facecolor="#0A0F1A")
        ax.set_title(title, color="#F1F5F9", fontsize=11.5, fontweight="bold", pad=8)

        z_f = 34.0 if exploded else 0.0
        z_b = -30.0 if exploded else 0.0
        alpha_f = 0.72 if exploded else 1.0

        items = [
            (parts["front_shell_body"], "#475569", (0, 0, z_f), alpha_f, 1.0),
            (parts["arc_metal_trim"], "#CBD5E1", (0, 0, z_f), 1.0, 1.15),
            (parts["back_cover"], "#334155", (0, 0, z_b), 1.0, 1.0),
            (parts["cyan_ring"], "#00F0FF", (0, 0, z_f), 1.0, 1.35),
            (parts["cam_lens"], "#090D16", (0, 0, z_f), 1.0, 0.9),
            (parts["sos_cap"], "#EF4444", (0, 0, z_f), 1.0, 1.2),
        ]
        if exploded:
            items += [
                (parts["pcb_cam"], "#22C55E", (0, 0, 13), 1.0, 1.1),
                (parts["pcb_mic"], "#FACC15", (0, 0, 8), 1.0, 1.1),
                (parts["pcb_spk_l"], "#F97316", (0, 0, 8), 1.0, 1.1),
                (parts["pcb_spk_r"], "#F97316", (0, 0, 8), 1.0, 1.1),
                (parts["pcb_amp"], "#A855F7", (0, 0, 3), 1.0, 1.1),
                (parts["pcb_mpu"], "#38BDF8", (0, 0, -3), 1.0, 1.1),
                (parts["pcb_gps"], "#EAB308", (0, 0, -5), 1.0, 1.1),
                (parts["pcb_esp32"], "#10B981", (0, 0, -11), 1.0, 1.1),
            ]

        all_tris = []
        all_colors = []
        all_pts = []

        for mesh, hex_col, shift, alpha, boost in items:
            m = mesh.copy()
            m.apply_translation(shift)
            all_tris.append(m.triangles)
            all_pts.append(m.vertices)

            normals = m.face_normals
            shade = np.clip(0.50 + 0.50 * np.abs(normals @ light_dir), 0.32, 1.0) * boost
            rgb = np.array([int(hex_col[1:3], 16), int(hex_col[3:5], 16), int(hex_col[5:7], 16)]) / 255.0
            f_colors = np.column_stack([
                np.clip(rgb[0] * shade, 0, 1),
                np.clip(rgb[1] * shade, 0, 1),
                np.clip(rgb[2] * shade, 0, 1),
                np.full(len(shade), alpha),
            ])
            all_colors.append(f_colors)

        # Combine into ONE Poly3DCollection so Matplotlib Z-sorts every triangle accurately!
        merged_tris = np.concatenate(all_tris, axis=0)
        merged_colors = np.concatenate(all_colors, axis=0)
        poly = Poly3DCollection(
            merged_tris,
            facecolors=merged_colors,
            edgecolors=(0.05, 0.08, 0.14, 0.14),
            linewidths=0.18,
            zsort="average",
        )
        ax.add_collection3d(poly)

        if exploded:
            labels = [
                (0, 4, 57, "Front Camera", "#22C55E"),
                (0, 31, 24, "INMP441 Mic", "#FACC15"),
                (-31, 24, 24, "Speaker", "#F97316"),
                (-22, 6, 17, "MAX98357A", "#C084FC"),
                (-17, -14, 11, "MPU6050", "#38BDF8"),
                (23, 10, 11, "NEO-6M GPS", "#EAB308"),
                (0, -5, -18, "ESP32 DevKit", "#34D399"),
            ]
            for lx, ly, lz, txt, col in labels:
                ax.text(lx, ly, lz, txt, color=col, fontsize=8, fontweight="bold", ha="center")

        pts = np.vstack(all_pts)
        mid = (pts.max(axis=0) + pts.min(axis=0)) / 2.0
        span = max(pts.ptp(axis=0)) * span_k
        ax.set_xlim(mid[0] - span, mid[0] + span)
        ax.set_ylim(mid[1] - span, mid[1] + span)
        ax.set_zlim(mid[2] - span, mid[2] + span)
        ax.set_box_aspect((1, 1, 1))
        ax.view_init(elev=elev, azim=azim)
        ax.set_axis_off()

    fig.suptitle(
        "MITRA SMRITI AI — Faceted Metallic Heart Pendant (Arc-Reactor Camera + Top Speaker Slots + Mic Apex)",
        color="#F8FAFC", fontsize=13.5, fontweight="bold", y=0.97
    )
    plt.tight_layout(rect=[0, 0, 1, 0.94])
    fig.savefig(png_path, dpi=180, facecolor="#0A0F1A")
    plt.close(fig)


def main():
    parts = build_pendant_geometry()

    front_stl = OUT_DIR / "Mitra_Pendant_Front_Shell.stl"
    back_stl = OUT_DIR / "Mitra_Pendant_Back_Cover.stl"
    asm_stl = OUT_DIR / "Mitra_Pendant_Complete_Assembly.stl"
    showcase_glb = OUT_DIR / "Mitra_Pendant_Showcase.glb"
    exploded_glb = OUT_DIR / "Mitra_Pendant_Exploded_View.glb"
    preview_png = OUT_DIR / "Mitra_Pendant_Preview.png"

    parts["front_shell_printable"].export(front_stl)
    parts["back_cover"].export(back_stl)
    asm_mesh = bool_union([parts["front_shell_printable"], parts["back_cover"], parts["cyan_ring"], parts["sos_cap"]])
    asm_mesh.export(asm_stl)

    # Closed multi-material GLB (opens in Windows 3D Viewer / Blender)
    scene_closed = trimesh.Scene([
        paint_mesh(parts["front_shell_body"], [58, 70, 88, 255]),
        paint_mesh(parts["arc_metal_trim"], [192, 204, 222, 255]),
        paint_mesh(parts["back_cover"], [40, 48, 62, 255]),
        paint_mesh(parts["cyan_ring"], [0, 240, 255, 255]),
        paint_mesh(parts["cam_lens"], [10, 14, 24, 255]),
        paint_mesh(parts["sos_cap"], [239, 68, 68, 255]),
    ])
    scene_closed.export(showcase_glb)

    # Exploded multi-material GLB
    def shifted(mesh, z_off, rgba):
        m = paint_mesh(mesh, rgba)
        m.apply_translation([0.0, 0.0, z_off])
        return m

    scene_exploded = trimesh.Scene([
        shifted(parts["front_shell_body"], 34.0, [58, 70, 88, 215]),
        shifted(parts["arc_metal_trim"], 34.0, [192, 204, 222, 255]),
        shifted(parts["cyan_ring"], 34.0, [0, 240, 255, 255]),
        shifted(parts["cam_lens"], 34.0, [10, 14, 24, 255]),
        shifted(parts["sos_cap"], 34.0, [239, 68, 68, 255]),
        shifted(parts["pcb_cam"], 13.0, [34, 197, 94, 255]),
        shifted(parts["pcb_mic"], 8.0, [250, 204, 21, 255]),
        shifted(parts["pcb_spk_l"], 8.0, [249, 115, 22, 255]),
        shifted(parts["pcb_spk_r"], 8.0, [249, 115, 22, 255]),
        shifted(parts["pcb_amp"], 3.0, [168, 85, 247, 255]),
        shifted(parts["pcb_mpu"], -3.0, [56, 189, 248, 255]),
        shifted(parts["pcb_gps"], -5.0, [234, 179, 8, 255]),
        shifted(parts["pcb_esp32"], -11.0, [16, 185, 129, 255]),
        shifted(parts["back_cover"], -30.0, [40, 48, 62, 255]),
    ])
    scene_exploded.export(exploded_glb)

    render_4panel_preview(parts, preview_png)

    print("FRONT_WATERTIGHT:", parts["front_shell_printable"].is_watertight, "FACES:", len(parts["front_shell_printable"].faces))
    print("BACK_WATERTIGHT :", parts["back_cover"].is_watertight, "FACES:", len(parts["back_cover"].faces))
    print("ASM_WATERTIGHT  :", asm_mesh.is_watertight, "FACES:", len(asm_mesh.faces))
    print("BOUNDS_MM       :", np.round(asm_mesh.bounds, 2).tolist())


if __name__ == "__main__":
    main()
