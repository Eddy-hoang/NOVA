"""Headless Blender 5.2 generator for the NOVA AIoT desktop robot conceptual 3D model.

Outputs (relative to this script's directory):
  - nova_robot.blend
  - nova_robot.glb   (also copied to apps/web/public/models/nova_robot.glb)
  - nova_robot.stl   (conceptual 3D-print enclosure mesh; verify PCB/LCD caliper dims before printing)

Run:
  "C:/Program Files/Blender Foundation/Blender 5.2/blender.exe" --background --python hardware/3d-models/generate_nova_robot.py
"""

from __future__ import annotations

import math
import os
import shutil
from pathlib import Path

import bmesh
import bpy


def clear_scene() -> None:
    bpy.ops.wm.read_factory_settings(use_empty=True)


def make_material(
    name: str,
    base_color: tuple[float, float, float, float],
    metallic: float = 0.0,
    roughness: float = 0.4,
    emission_color: tuple[float, float, float, float] | None = None,
    emission_strength: float = 0.0,
) -> bpy.types.Material:
    mat = bpy.data.materials.new(name=name)
    mat.use_nodes = True
    bsdf = mat.node_tree.nodes.get("Principled BSDF")
    if bsdf is not None:
        bsdf.inputs["Base Color"].default_value = base_color
        bsdf.inputs["Metallic"].default_value = metallic
        bsdf.inputs["Roughness"].default_value = roughness
        if emission_color is not None and "Emission Color" in bsdf.inputs:
            bsdf.inputs["Emission Color"].default_value = emission_color
            bsdf.inputs["Emission Strength"].default_value = emission_strength
    return mat


def add_rounded_box(
    name: str,
    size: tuple[float, float, float],
    location: tuple[float, float, float],
    bevel_width: float,
    segments: int,
    material: bpy.types.Material,
) -> bpy.types.Object:
    mesh = bpy.data.meshes.new(name)
    obj = bpy.data.objects.new(name, mesh)
    bpy.context.collection.objects.link(obj)
    bm = bmesh.new()
    bmesh.ops.create_cube(bm, size=1.0)
    bmesh.ops.scale(bm, vec=size, verts=bm.verts)
    if bevel_width > 0.0:
        bmesh.ops.bevel(
            bm,
            geom=list(bm.edges),
            offset=bevel_width,
            segments=segments,
            affect="EDGES",
            clamp_overlap=True,
        )
    bm.to_mesh(mesh)
    bm.free()
    obj.location = location
    obj.data.materials.append(material)
    for poly in obj.data.polygons:
        poly.use_smooth = True
    return obj


def add_cylinder(
    name: str,
    radius: float,
    depth: float,
    location: tuple[float, float, float],
    rotation: tuple[float, float, float],
    material: bpy.types.Material,
    vertices: int = 32,
) -> bpy.types.Object:
    bpy.ops.mesh.primitive_cylinder_add(
        vertices=vertices,
        radius=radius,
        depth=depth,
        location=location,
        rotation=rotation,
    )
    obj = bpy.context.active_object
    obj.name = name
    obj.data.materials.append(material)
    for poly in obj.data.polygons:
        poly.use_smooth = True
    return obj


def add_face_screen_plane(
    name: str,
    width: float,
    height: float,
    location: tuple[float, float, float],
    material: bpy.types.Material,
) -> bpy.types.Object:
    """Front-facing (+Y or -Y -> we face +Z front? We orient robot facing +Y/+Z standard glTF: front is +Z!)."""
    # Standard glTF: +Y is UP, +Z is FRONT. Blender uses +Z UP, -Y FRONT (glTF exporter converts automatically).
    # So in Blender space: Z = up, -Y = front, +X = right.
    bpy.ops.mesh.primitive_plane_add(
        size=1.0,
        location=location,
        rotation=(math.radians(90.0), 0.0, 0.0),
    )
    obj = bpy.context.active_object
    obj.name = name
    obj.scale = (width, height, 1.0)
    bpy.ops.object.transform_apply(location=False, rotation=False, scale=True)
    obj.data.materials.append(material)
    return obj


def build_nova_robot() -> None:
    clear_scene()

    # Materials (1 unit = 1 meter -> ~0.092m x 0.088m x 0.096m desk companion)
    mat_shell = make_material("NovaShell", (0.14, 0.17, 0.23, 1.0), metallic=0.15, roughness=0.35)
    mat_base = make_material("NovaBase", (0.06, 0.08, 0.11, 1.0), metallic=0.1, roughness=0.72)
    mat_bezel = make_material("NovaBezel", (0.03, 0.04, 0.06, 1.0), metallic=0.25, roughness=0.20)
    mat_accent = make_material(
        "NovaCyanAccent",
        (0.15, 0.85, 0.96, 1.0),
        metallic=0.1,
        roughness=0.2,
        emission_color=(0.15, 0.85, 0.96, 1.0),
        emission_strength=1.4,
    )
    mat_screen = make_material(
        "NovaFaceScreenMat",
        (0.04, 0.07, 0.14, 1.0),
        metallic=0.05,
        roughness=0.15,
        emission_color=(0.06, 0.12, 0.22, 1.0),
        emission_strength=0.4,
    )
    mat_lens = make_material("NovaCameraLens", (0.02, 0.02, 0.03, 1.0), metallic=0.85, roughness=0.08)
    mat_metal = make_material("NovaBrushedMetal", (0.55, 0.60, 0.68, 1.0), metallic=0.85, roughness=0.28)

    # 1. Weighted anti-slip base pedestal (Z: 0.000 -> 0.012)
    add_rounded_box(
        "NovaBasePedestal",
        size=(0.078, 0.074, 0.012),
        location=(0.0, 0.0, 0.006),
        bevel_width=0.003,
        segments=3,
        material=mat_base,
    )

    # 2. Main desktop body shell (Z: 0.010 -> 0.098)
    add_rounded_box(
        "NovaBodyShell",
        size=(0.092, 0.086, 0.088),
        location=(0.0, 0.0, 0.054),
        bevel_width=0.014,
        segments=5,
        material=mat_shell,
    )

    # 3. Recessed front LCD bezel (front is -Y in Blender -> +Z in glTF)
    add_rounded_box(
        "NovaFrontBezel",
        size=(0.070, 0.008, 0.058),
        location=(0.0, -0.0415, 0.055),
        bevel_width=0.004,
        segments=3,
        material=mat_bezel,
    )

    # 4. Cyan status halo rim around bezel
    add_rounded_box(
        "NovaStatusHalo",
        size=(0.073, 0.003, 0.061),
        location=(0.0, -0.0402, 0.055),
        bevel_width=0.004,
        segments=3,
        material=mat_accent,
    )

    # 5. UV-mapped front LCD screen plane for Three.js dynamic CanvasTexture
    add_face_screen_plane(
        "NovaFaceScreen",
        width=0.062,
        height=0.050,
        location=(0.0, -0.0462, 0.055),
        material=mat_screen,
    )

    # 6. Top camera bezel & OV3660 lens aperture (front-top)
    add_cylinder(
        "NovaCameraRing",
        radius=0.0065,
        depth=0.005,
        location=(0.0, -0.042, 0.090),
        rotation=(math.radians(90.0), 0.0, 0.0),
        material=mat_metal,
    )
    add_cylinder(
        "NovaCameraLens",
        radius=0.0042,
        depth=0.006,
        location=(0.0, -0.0425, 0.090),
        rotation=(math.radians(90.0), 0.0, 0.0),
        material=mat_lens,
    )

    # 7. Top Push-to-Talk (PTT) tactile button + INMP441 mic port
    add_cylinder(
        "NovaPttButton",
        radius=0.010,
        depth=0.004,
        location=(0.0, -0.006, 0.099),
        rotation=(0.0, 0.0, 0.0),
        material=mat_accent,
    )
    add_cylinder(
        "NovaMicPort",
        radius=0.0022,
        depth=0.003,
        location=(-0.022, -0.018, 0.0982),
        rotation=(0.0, 0.0, 0.0),
        material=mat_bezel,
    )

    # 8. Decorative side acoustic ear-pods / MAX98357A speaker grilles
    for side_idx, x_sign in enumerate((-1.0, 1.0)):
        side_name = "Left" if x_sign < 0 else "Right"
        add_cylinder(
            f"NovaSpeakerPod_{side_name}",
            radius=0.017,
            depth=0.008,
            location=(x_sign * 0.047, 0.004, 0.055),
            rotation=(0.0, math.radians(90.0), 0.0),
            material=mat_bezel,
        )
        add_cylinder(
            f"NovaSpeakerRing_{side_name}",
            radius=0.013,
            depth=0.009,
            location=(x_sign * 0.0475, 0.004, 0.055),
            rotation=(0.0, math.radians(90.0), 0.0),
            material=mat_metal if side_idx == 0 else mat_metal,
        )

    # 9. Rear USB-C service port surround (+Y is rear in Blender)
    add_rounded_box(
        "NovaUsbCPort",
        size=(0.012, 0.004, 0.006),
        location=(0.0, 0.0425, 0.022),
        bevel_width=0.0015,
        segments=2,
        material=mat_metal,
    )

    # 10. Studio lighting & camera for Blender preview (.blend)
    bpy.ops.object.light_add(type="AREA", location=(0.25, -0.30, 0.35))
    key_light = bpy.context.active_object
    key_light.name = "NovaKeyLight"
    key_light.data.energy = 25.0

    bpy.ops.object.camera_add(
        location=(0.16, -0.22, 0.13),
        rotation=(math.radians(74.0), 0.0, math.radians(36.0)),
    )
    cam = bpy.context.active_object
    cam.name = "NovaPreviewCamera"
    bpy.context.scene.camera = cam


def export_assets() -> None:
    out_dir = Path(__file__).resolve().parent
    blend_path = out_dir / "nova_robot.blend"
    glb_path = out_dir / "nova_robot.glb"
    stl_path = out_dir / "nova_robot.stl"

    # Save .blend
    bpy.ops.wm.save_as_mainfile(filepath=str(blend_path))

    # Select only mesh objects for GLB & STL export
    bpy.ops.object.select_all(action="DESELECT")
    for obj in bpy.data.objects:
        if obj.type == "MESH":
            obj.select_set(True)

    # Export GLB (glTF 2.0 binary, Y-up standard for Three.js)
    bpy.ops.export_scene.gltf(
        filepath=str(glb_path),
        export_format="GLB",
        use_selection=True,
        export_yup=True,
        export_materials="EXPORT",
    )

    # Export STL (Blender 5.x native wm.stl_export)
    if hasattr(bpy.ops.wm, "stl_export"):
        bpy.ops.wm.stl_export(
            filepath=str(stl_path),
            export_selected_objects=True,
            global_scale=1000.0,  # meters -> millimeters for 3D slicers
        )
    else:
        bpy.ops.export_mesh.stl(
            filepath=str(stl_path),
            use_selection=True,
            global_scale=1000.0,
        )

    # Copy GLB to apps/web/public/models/nova_robot.glb for Three.js Digital Twin
    repo_root = out_dir.parent.parent
    web_models_dir = repo_root / "apps" / "web" / "public" / "models"
    web_models_dir.mkdir(parents=True, exist_ok=True)
    web_glb_path = web_models_dir / "nova_robot.glb"
    shutil.copy2(glb_path, web_glb_path)

    print(f"[NOVA 3D] Exported BLEND: {blend_path} ({os.path.getsize(blend_path)} bytes)")
    print(f"[NOVA 3D] Exported GLB  : {glb_path} ({os.path.getsize(glb_path)} bytes)")
    print(f"[NOVA 3D] Exported STL  : {stl_path} ({os.path.getsize(stl_path)} bytes)")
    print(f"[NOVA 3D] Copied Web GLB: {web_glb_path} ({os.path.getsize(web_glb_path)} bytes)")


if __name__ == "__main__":
    build_nova_robot()
    export_assets()
