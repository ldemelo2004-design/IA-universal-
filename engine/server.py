"""Authenticated image-to-mesh adapter for a personally hosted TripoSR checkout."""
import os, secrets, subprocess, tempfile, sys, io
from pathlib import Path
from threading import Lock
from fastapi import FastAPI, UploadFile, File, Header, HTTPException
from fastapi.responses import Response
from PIL import Image
import trimesh

app = FastAPI()
lock = Lock()
root = Path(os.environ["TRIPOSR_DIR"]).resolve()
token = os.environ["UNIVERSAL_TOKEN"]
assert len(token) >= 32
Image.MAX_IMAGE_PIXELS = 24_000_000

@app.post("/v1/reconstruct")
def reconstruct(image: UploadFile = File(...), authorization: str = Header(default="")):
    if not secrets.compare_digest(authorization, "Bearer " + token):
        raise HTTPException(401, "Unauthorized")
    data = image.file.read(20*1024*1024+1)
    if len(data) > 20*1024*1024:
        raise HTTPException(413, "File too large")
    if not lock.acquire(blocking=False):
        raise HTTPException(429, "Engine busy")
    try:
        with tempfile.TemporaryDirectory() as temp:
            path = Path(temp)
            try:
                im = Image.open(io.BytesIO(data))
                im.load()
                if im.width * im.height > 24_000_000:
                    raise ValueError("Too large")
                im.convert("RGBA").save(path/"reference.png")
            except Exception:
                raise HTTPException(400, "Invalid image")
            try:
                subprocess.run([sys.executable, str(root/"run.py"), str(path/"reference.png"),
                    "--output-dir", str(path/"out"), "--model-save-format", "obj",
                    "--bake-texture", "--texture-resolution", "1024",
                    "--device", os.environ.get("TRIPOSR_DEVICE","cuda")],
                    cwd=root, check=True, timeout=900, capture_output=True)
                obj = next((path/"out").rglob("*.obj"))
                scene = trimesh.load(obj, force="scene", process=False)
                if not scene.geometry or sum(len(m.faces) for m in scene.geometry.values()) == 0:
                    raise ValueError("Empty mesh")
                # A baked texture must survive conversion; fail rather than return an untextured result.
                if not any(getattr(getattr(m.visual,"material",None),"image",None) is not None or getattr(getattr(m.visual,"material",None),"baseColorTexture",None) is not None for m in scene.geometry.values()):
                    raise ValueError("Baked texture not linked to mesh")
                glb = scene.export(file_type="glb")
                if not glb.startswith(b"glTF"):
                    raise ValueError("Invalid GLB")
                return Response(glb, media_type="model/gltf-binary")
            except Exception as exc:
                raise HTTPException(502, "Reconstruction failed: "+type(exc).__name__)
    finally:
        lock.release()
