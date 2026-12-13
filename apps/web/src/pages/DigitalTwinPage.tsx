import { useEffect, useRef, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import * as THREE from "three";
import { OrbitControls } from "three/examples/jsm/controls/OrbitControls.js";
import { GLTFLoader } from "three/examples/jsm/loaders/GLTFLoader.js";
import { Box, Cpu, RefreshCw, RotateCcw, ShieldAlert } from "lucide-react";
import { otaApi } from "@/api/otaApi";
import { Badge } from "@/components/ui/Badge";
import { Button } from "@/components/ui/Button";
import {
  Card,
  CardContent,
  CardDescription,
  CardHeader,
  CardTitle,
} from "@/components/ui/Card";
import { ProblemAlert } from "@/components/ui/ProblemAlert";
import { useToast } from "@/components/ui/Toaster";
import { robotsApi } from "@/lib/api";
import { useRealtime } from "@/lib/ws";

import { ALL_ROBOT_EMOTIONS as EXPRESSIONS, type RobotEmotion as NovaExpression } from "@/lib/types";

// Heartbeats can carry FSM states. Mirror nova_emotion_from_robot_state on the robot.
function twinExpression(state?: string): NovaExpression {
  switch (state) {
    case "CONNECTING": return "THINKING";
    case "EXECUTING": return "HAPPY";
    case "OFFLINE": return "SAD";
    default: return EXPRESSIONS.find((value) => value === state) ?? "IDLE";
  }
}

function drawFaceOnCanvas(canvas: HTMLCanvasElement, expression: NovaExpression) {
  const ctx = canvas.getContext("2d");
  if (!ctx) return;

  ctx.fillStyle = "#080f1f";
  ctx.fillRect(0, 0, canvas.width, canvas.height);

  const colorMap: Record<NovaExpression, string> = {
    IDLE: "#38e8ff",
    LISTENING: "#22d3ee",
    THINKING: "#c4b5fd",
    SPEAKING: "#38e8ff",
    HAPPY: "#34d399",
    SAD: "#60a5fa",
    SURPRISED: "#fbbf24",
    SLEEPING: "#94a3b8",
    ERROR: "#f87171",
  };
  const stroke = colorMap[expression];
  ctx.fillStyle = stroke;
  ctx.strokeStyle = stroke;
  ctx.lineWidth = 10;
  ctx.lineCap = "round";

  const drawPillEye = (cx: number, cy: number, rx: number, ry: number) => {
    ctx.beginPath();
    ctx.roundRect(cx - rx, cy - ry, rx * 2, ry * 2, rx);
    ctx.fill();
  };

  if (expression === "ERROR") {
    for (const cx of [165, 347]) {
      ctx.beginPath();
      ctx.moveTo(cx - 28, 122);
      ctx.lineTo(cx + 28, 178);
      ctx.moveTo(cx + 28, 122);
      ctx.lineTo(cx - 28, 178);
      ctx.stroke();
    }
    ctx.beginPath();
    ctx.arc(256, 290, 44, Math.PI * 1.15, Math.PI * 1.85);
    ctx.stroke();
  } else if (expression === "SLEEPING") {
    for (const cx of [165, 347]) {
      ctx.beginPath();
      ctx.arc(cx, 155, 34, Math.PI * 0.1, Math.PI * 0.9);
      ctx.stroke();
    }
    ctx.font = "bold 36px sans-serif";
    ctx.fillText("Z", 390, 96);
  } else if (expression === "HAPPY") {
    for (const cx of [165, 347]) {
      ctx.beginPath();
      ctx.arc(cx, 165, 34, Math.PI * 1.1, Math.PI * 1.9);
      ctx.stroke();
    }
    ctx.beginPath();
    ctx.arc(256, 232, 46, Math.PI * 0.15, Math.PI * 0.85);
    ctx.stroke();
  } else {
    const eyeH = expression === "LISTENING" ? 56 : 42;
    drawPillEye(165, 150, 28, eyeH);
    drawPillEye(347, 150, 28, eyeH);

    if (expression === "THINKING") {
      for (const x of [214, 256, 298]) {
        ctx.beginPath();
        ctx.arc(x, 260, 10, 0, Math.PI * 2);
        ctx.fill();
      }
    } else if (expression === "SPEAKING") {
      const heights = [26, 48, 72, 48, 26];
      heights.forEach((h, idx) => {
        const x = 186 + idx * 35;
        ctx.beginPath();
        ctx.roundRect(x - 7, 256 - h / 2, 14, h, 7);
        ctx.fill();
      });
    } else if (expression === "SURPRISED") {
      ctx.beginPath();
      ctx.arc(256, 260, 26, 0, Math.PI * 2);
      ctx.stroke();
    } else if (expression === "SAD") {
      ctx.beginPath();
      ctx.arc(256, 290, 42, Math.PI * 1.15, Math.PI * 1.85);
      ctx.stroke();
    } else {
      ctx.beginPath();
      ctx.arc(256, 235, 42, Math.PI * 0.15, Math.PI * 0.85);
      ctx.stroke();
    }
  }

  ctx.fillStyle = "#94a3b8";
  ctx.font = "600 22px monospace";
  ctx.textAlign = "center";
  ctx.fillText(expression, 256, 368);
}

export function DigitalTwinPage() {
  const containerRef = useRef<HTMLDivElement | null>(null);
  const faceCanvasRef = useRef<HTMLCanvasElement | null>(null);
  const faceTextureRef = useRef<THREE.CanvasTexture | null>(null);
  const [expression, setExpression] = useState<NovaExpression>("IDLE");
  const [webglStatus, setWebglStatus] = useState<"loading" | "ready" | "fallback">("loading");
  const { status: wsStatus } = useRealtime();
  const { pushToast } = useToast();
  const queryClient = useQueryClient();

  const robotsQuery = useQuery({
    queryKey: ["robots"],
    queryFn: robotsApi.list,
  });

  const otaQuery = useQuery({
    queryKey: ["ota-releases"],
    queryFn: otaApi.listReleases,
  });

  const rollbackMutation = useMutation({
    mutationFn: otaApi.rollbackRelease,
    onSuccess: (rel) => {
      queryClient.invalidateQueries({ queryKey: ["ota-releases"] });
      pushToast({
        title: `Manifest ${rel.version} withdrawn from the registry`,
        tone: "warning",
      });
    },
  });

  useEffect(() => {
    if (faceCanvasRef.current) {
      drawFaceOnCanvas(faceCanvasRef.current, expression);
      if (faceTextureRef.current) {
        faceTextureRef.current.needsUpdate = true;
      }
    }
  }, [expression]);

  useEffect(() => {
    const container = containerRef.current;
    if (!container) return;

    if (typeof WebGL2RenderingContext === "undefined") {
      setWebglStatus("fallback");
      return;
    }
    const faceCanvas = document.createElement("canvas");
    faceCanvas.width = 512;
    faceCanvas.height = 412;
    drawFaceOnCanvas(faceCanvas, expression);
    faceCanvasRef.current = faceCanvas;

    let renderer: THREE.WebGLRenderer | null = null;
    try {
      renderer = new THREE.WebGLRenderer({ antialias: true, alpha: true });
    } catch {
      setWebglStatus("fallback");
      return;
    }

    const width = container.clientWidth || 640;
    const height = container.clientHeight || 420;
    renderer.setSize(width, height);
    renderer.setPixelRatio(Math.min(window.devicePixelRatio || 1, 2));
    container.innerHTML = "";
    container.appendChild(renderer.domElement);

    const scene = new THREE.Scene();
    const camera = new THREE.PerspectiveCamera(38, width / height, 0.01, 20);
    camera.position.set(0.14, 0.11, 0.22);

    const controls = new OrbitControls(camera, renderer.domElement);
    controls.enableDamping = true;
    controls.target.set(0, 0.055, 0);

    scene.add(new THREE.AmbientLight(0xffffff, 1.1));
    const dirLight = new THREE.DirectionalLight(0x9be7ff, 1.8);
    dirLight.position.set(0.5, 0.8, 0.7);
    scene.add(dirLight);

    const faceTexture = new THREE.CanvasTexture(faceCanvas);
    faceTexture.colorSpace = THREE.SRGBColorSpace;
    faceTexture.flipY = false;
    faceTextureRef.current = faceTexture;

    const loader = new GLTFLoader();
    let modelRoot: THREE.Object3D | null = null;
    let disposed = false;
    const disposeModel = (root: THREE.Object3D) => {
      root.traverse((obj) => {
        if (!(obj instanceof THREE.Mesh)) return;
        obj.geometry.dispose();
        const materials = Array.isArray(obj.material) ? obj.material : [obj.material];
        materials.forEach((material) => material.dispose());
      });
    };

    loader.load(
      "/models/nova_robot.glb",
      (gltf) => {
        if (disposed) {
          disposeModel(gltf.scene);
          return;
        }
        modelRoot = gltf.scene;
        modelRoot.traverse((obj) => {
          if ((obj as THREE.Mesh).isMesh) {
            const mesh = obj as THREE.Mesh;
            if (mesh.name === "NovaFaceScreen" || mesh.name === "Plane") {
              if (!Array.isArray(mesh.material)) mesh.material.dispose();
              mesh.material = new THREE.MeshBasicMaterial({ map: faceTexture });
            }
          }
        });
        scene.add(modelRoot);
        setWebglStatus("ready");
      },
      undefined,
      () => {
        if (!disposed) setWebglStatus("fallback");
      }
    );

    let frameId = 0;
    const animate = () => {
      frameId = requestAnimationFrame(animate);
      if (modelRoot) {
        modelRoot.rotation.y += 0.002;
      }
      controls.update();
      renderer?.render(scene, camera);
    };
    animate();

    const handleResize = () => {
      if (!container || !renderer) return;
      const w = container.clientWidth || 640;
      const h = container.clientHeight || 420;
      camera.aspect = w / h;
      camera.updateProjectionMatrix();
      renderer.setSize(w, h);
    };
    window.addEventListener("resize", handleResize);

    return () => {
      disposed = true;
      if (modelRoot) disposeModel(modelRoot);
      faceCanvasRef.current = null;
      faceTextureRef.current = null;
      cancelAnimationFrame(frameId);
      window.removeEventListener("resize", handleResize);
      controls.dispose();
      faceTexture.dispose();
      renderer?.dispose();
      container.innerHTML = "";
    };
  }, []);

  const primaryRobot = robotsQuery.data?.items[0];
  const liveExpression = twinExpression(
    primaryRobot?.status === "OFFLINE" ? "OFFLINE" : primaryRobot?.emotionState
  );
  useEffect(() => setExpression(liveExpression), [primaryRobot?.id, liveExpression]);

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h1 className="text-2xl font-bold tracking-tight">
            3D Digital Twin &amp; OTA Releases
          </h1>
          <p className="mt-1 text-sm text-muted-foreground">
            Interactive Three.js viewer loading Blender 5.2 asset{" "}
            <code>/models/nova_robot.glb</code> with live expression texture sync
            and safe OTA manifest tracking.
          </p>
        </div>
        <div className="flex items-center gap-2">
          <Badge variant={wsStatus === "connected" ? "success" : "secondary"}>
            WS: {wsStatus}
          </Badge>
          <Badge variant="outline">Model: nova_robot.glb</Badge>
        </div>
      </div>

      <div className="grid gap-6 lg:grid-cols-3">
        <Card className="lg:col-span-2">
          <CardHeader className="flex flex-row items-center justify-between">
            <div>
              <CardTitle className="flex items-center gap-2 text-base">
                <Box className="h-4 w-4 text-primary" />
                NOVA Desk Companion — WebGL Twin
              </CardTitle>
              <CardDescription>
                Drag to orbit, scroll to zoom. Front LCD renders live expression{" "}
                <strong>{expression}</strong>.
              </CardDescription>
            </div>
            <Badge variant={webglStatus === "ready" ? "success" : "secondary"}>
              {webglStatus === "ready"
                ? "WebGL Active"
                : webglStatus === "loading"
                  ? "Loading GLB"
                  : "Headless Fallback"}
            </Badge>
          </CardHeader>
          <CardContent>
            <div
              ref={containerRef}
              data-testid="digital-twin-viewport"
              className="flex h-[380px] w-full items-center justify-center overflow-hidden rounded-xl border border-border bg-slate-950/90 text-xs text-slate-400"
            >
              {webglStatus === "fallback" && (
                <span>
                  3D preview unavailable. Expression: {expression}
                </span>
              )}
            </div>
          </CardContent>
        </Card>

        <Card>
          <CardHeader>
            <CardTitle className="flex items-center gap-2 text-base">
              <Cpu className="h-4 w-4 text-primary" />
              Expression &amp; Robot Sync
            </CardTitle>
            <CardDescription>
              {primaryRobot
                ? `Linked robot: ${primaryRobot.name} (${primaryRobot.status})`
                : "Preview all 9 firmware expressions on the 3D faceplate."}
            </CardDescription>
          </CardHeader>
          <CardContent className="space-y-4">
            <div className="grid grid-cols-3 gap-2">
              {EXPRESSIONS.map((exp) => (
                <Button
                  key={exp}
                  size="sm"
                  variant={expression === exp ? "default" : "outline"}
                  onClick={() => setExpression(exp)}
                  className="text-xs"
                >
                  {exp}
                </Button>
              ))}
            </div>
            {primaryRobot && (
              <Button
                variant="secondary"
                size="sm"
                className="w-full"
                onClick={() => setExpression(liveExpression)}
              >
                <RefreshCw className="h-3.5 w-3.5" />
                Sync with Robot State ({liveExpression})
              </Button>
            )}
          </CardContent>
        </Card>
      </div>

      <Card>
        <CardHeader>
          <CardTitle className="flex items-center gap-2 text-base">
            <ShieldAlert className="h-4 w-4 text-primary" />
            Firmware OTA Manifest Registry (Safe Staging)
          </CardTitle>
          <CardDescription>
            Manifests with a declared SHA-256 digest for ESP32-S3 dual-partition{" "}
            <code>ota_0/ota_1</code>. Physical flashing requires explicit user
            authorization and never triggers automatically.
          </CardDescription>
        </CardHeader>
        <CardContent>
          {rollbackMutation.error && <ProblemAlert error={rollbackMutation.error} />}
          {otaQuery.error && <ProblemAlert error={otaQuery.error} />}
          {otaQuery.data?.items.length ? (
            <div className="divide-y divide-border" data-testid="ota-release-list">
              {otaQuery.data.items.map((rel) => (
                <div
                  key={rel.id}
                  className="flex flex-wrap items-center justify-between gap-3 py-3"
                >
                  <div>
                    <div className="flex items-center gap-2">
                      <span className="font-mono text-sm font-semibold">
                        v{rel.version}
                      </span>
                      <Badge variant="outline">{rel.channel}</Badge>
                      <Badge
                        variant={
                          rel.status === "ROLLED_BACK" ? "warning" : "success"
                        }
                      >
                        {rel.status}
                      </Badge>
                    </div>
                    <p className="mt-1 font-mono text-[11px] text-muted-foreground">
                      SHA-256: {rel.sha256.slice(0, 24)}… ·{" "}
                      {(rel.binarySizeBytes / 1024).toFixed(1)} KB
                    </p>
                  </div>
                  {rel.status !== "ROLLED_BACK" && rel.rollbackAllowed && (
                    <Button
                      size="sm"
                      variant="outline"
                      onClick={() => rollbackMutation.mutate(rel.id)}
                      disabled={rollbackMutation.isPending}
                    >
                      <RotateCcw className="h-3.5 w-3.5" />
                      Withdraw manifest
                    </Button>
                  )}
                </div>
              ))}
            </div>
          ) : (
            <p className="text-sm text-muted-foreground">
              No OTA manifests staged yet.
            </p>
          )}
        </CardContent>
      </Card>
    </div>
  );
}
