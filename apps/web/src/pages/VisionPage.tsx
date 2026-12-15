import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { type ChangeEvent, type FormEvent, useCallback, useEffect, useRef, useState } from "react";
import {
  Camera,
  CameraOff,
  ChevronDown,
  ChevronUp,
  Eye,
  Image as ImageIcon,
  Maximize2,
  RefreshCw,
  ScanFace,
  ShieldCheck,
  Sparkles,
  Trash2,
  Upload,
  UserPlus,
} from "lucide-react";
import {
  type DetectedFaceDto,
  type FaceEventDto,
  type VisionGalleryItemDto,
  type VisionGalleryMode,
  visionGalleryApi,
} from "@/api/visionApi";
import { AuthorizedImage } from "@/components/AuthorizedImage";
import { Badge } from "@/components/ui/Badge";
import { Button } from "@/components/ui/Button";
import {
  Card,
  CardContent,
  CardDescription,
  CardHeader,
  CardTitle,
} from "@/components/ui/Card";
import { Dialog } from "@/components/ui/Dialog";
import { Input } from "@/components/ui/Input";
import { ProblemAlert } from "@/components/ui/ProblemAlert";
import { Skeleton } from "@/components/ui/Skeleton";
import { Tabs, TabsContent, TabsList, TabsTrigger } from "@/components/ui/Tabs";
import { useToast } from "@/components/ui/Toaster";
import { formatRelativeTime, formatTimestamp } from "@/lib/utils";

type GallerySourceFilter = "ALL" | "ROBOT_CAMERA" | "WEBCAM" | "WEB_UPLOAD";

const GALLERY_MODES: ReadonlyArray<{ value: VisionGalleryMode; label: string }> = [
  { value: "describe", label: "Describe Scene" },
  { value: "ocr", label: "OCR Extract Text" },
  { value: "explain", label: "Explain / Study" },
  { value: "solve", label: "Solve Problem" },
  { value: "summarize", label: "Summarize" },
];

function readFileAsImagePayload(
  file: File
): Promise<{ base64: string; mimeType: string; previewUrl: string }> {
  return new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onerror = () => reject(new Error("Failed to read image file."));
    reader.onload = () => {
      const result = String(reader.result ?? "");
      const idx = result.indexOf(",");
      resolve({
        base64: idx >= 0 ? result.slice(idx + 1) : result,
        mimeType: file.type || "image/png",
        previewUrl: result,
      });
    };
    reader.readAsDataURL(file);
  });
}

function captureVideoFrame(video: HTMLVideoElement): {
  base64: string;
  mimeType: string;
  previewUrl: string;
} | null {
  const width = video.videoWidth || 640;
  const height = video.videoHeight || 480;
  if (width <= 0 || height <= 0) return null;
  const canvas = document.createElement("canvas");
  canvas.width = width;
  canvas.height = height;
  const ctx = canvas.getContext("2d");
  if (!ctx) return null;
  ctx.drawImage(video, 0, 0, width, height);
  const dataUrl = canvas.toDataURL("image/jpeg", 0.88);
  const idx = dataUrl.indexOf(",");
  return {
    base64: idx >= 0 ? dataUrl.slice(idx + 1) : dataUrl,
    mimeType: "image/jpeg",
    previewUrl: dataUrl,
  };
}

function FaceBoundingOverlay({ detections }: { detections: DetectedFaceDto[] }) {
  if (detections.length === 0) return null;
  return (
    <svg
      viewBox="0 0 100 100"
      preserveAspectRatio="none"
      className="pointer-events-none absolute inset-0 h-full w-full"
      aria-label="Face detection bounding boxes"
    >
      {detections.map((face, idx) => {
        const recognized =
          Boolean(face.matchedName) &&
          face.matchedName?.toLowerCase() !== "unknown";
        const stroke = recognized ? "#10b981" : "#f59e0b";
        const x = Math.max(0, Math.min(98, face.x * 100));
        const y = Math.max(0, Math.min(98, face.y * 100));
        const w = Math.max(4, Math.min(100 - x, face.w * 100));
        const h = Math.max(4, Math.min(100 - y, face.h * 100));
        const confPct =
          typeof face.confidence === "number"
            ? ` ${Math.round(face.confidence * 100)}%`
            : "";
        const label = `${face.matchedName || "Unknown"}${confPct}`;
        return (
          <g key={`${idx}-${label}`}>
            <rect
              x={x}
              y={y}
              width={w}
              height={h}
              fill="none"
              stroke={stroke}
              strokeWidth="0.9"
              rx="1.2"
            />
            <rect
              x={x}
              y={Math.max(0, y - 6)}
              width={Math.min(100 - x, Math.max(18, label.length * 2.1 + 3))}
              height="6"
              fill={stroke}
              rx="0.8"
            />
            <text
              x={x + 1.2}
              y={Math.max(4.2, y - 1.5)}
              fill="#020617"
              fontSize="3.4"
              fontWeight="700"
            >
              {label}
            </text>
          </g>
        );
      })}
    </svg>
  );
}

export function VisionPage() {
  const queryClient = useQueryClient();
  const { pushToast } = useToast();
  const [activeTab, setActiveTab] = useState("gallery");

  // Shared webcam stream ref (one active stream at a time across tabs)
  const galleryVideoRef = useRef<HTMLVideoElement | null>(null);
  const monitorVideoRef = useRef<HTMLVideoElement | null>(null);
  const streamRef = useRef<MediaStream | null>(null);
  const [camActiveFor, setCamActiveFor] = useState<"gallery" | "monitor" | null>(
    null
  );
  const [cameraError, setCameraError] = useState<string | null>(null);

  // Gallery state
  const [mode, setMode] = useState<VisionGalleryMode>("describe");
  const [prompt, setPrompt] = useState("");
  const [uploadB64, setUploadB64] = useState("");
  const [uploadMime, setUploadMime] = useState("image/jpeg");
  const [uploadPreview, setUploadPreview] = useState("");
  const [sourceFilter, setSourceFilter] = useState<GallerySourceFilter>("ALL");
  const [expandedTextId, setExpandedTextId] = useState<string | null>(null);
  const [lightboxItem, setLightboxItem] = useState<VisionGalleryItemDto | null>(
    null
  );

  // Face monitor state
  const [autoScan, setAutoScan] = useState(false);
  const [lastScanResult, setLastScanResult] = useState<FaceEventDto | null>(null);
  const [scanFallbackB64, setScanFallbackB64] = useState("");
  const [scanFallbackMime, setScanFallbackMime] = useState("image/jpeg");

  // Face enrollment form state
  const [enrollName, setEnrollName] = useState("");
  const [enrollRole, setEnrollRole] = useState("");
  const [enrollConsent, setEnrollConsent] = useState(false);
  const [enrollB64, setEnrollB64] = useState("");
  const [enrollMime, setEnrollMime] = useState("image/jpeg");
  const [enrollPreview, setEnrollPreview] = useState("");

  const historyQuery = useQuery({
    queryKey: ["vision-history"],
    queryFn: visionGalleryApi.history,
  });

  const facesQuery = useQuery({
    queryKey: ["face-profiles"],
    queryFn: visionGalleryApi.listFaces,
  });

  const faceEventsQuery = useQuery({
    queryKey: ["face-events"],
    queryFn: visionGalleryApi.listFaceEvents,
  });

  const stopCamera = useCallback(() => {
    if (streamRef.current) {
      streamRef.current.getTracks().forEach((t) => t.stop());
      streamRef.current = null;
    }
    if (galleryVideoRef.current) galleryVideoRef.current.srcObject = null;
    if (monitorVideoRef.current) monitorVideoRef.current.srcObject = null;
    setCamActiveFor(null);
    setAutoScan(false);
  }, []);

  const startCamera = useCallback(
    async (target: "gallery" | "monitor") => {
      setCameraError(null);
      stopCamera();
      if (!navigator.mediaDevices?.getUserMedia) {
        setCameraError("Trình duyệt không hỗ trợ webcam (getUserMedia).");
        return;
      }
      try {
        const stream = await navigator.mediaDevices.getUserMedia({
          video: { width: { ideal: 640 }, height: { ideal: 480 } },
          audio: false,
        });
        streamRef.current = stream;
        setCamActiveFor(target);
      } catch (err) {
        setCameraError(
          err instanceof Error
            ? err.message
            : "Không thể truy cập camera trình duyệt."
        );
      }
    },
    [stopCamera]
  );

  useEffect(() => {
    const stream = streamRef.current;
    if (!stream || !camActiveFor) return;
    const videoEl =
      camActiveFor === "gallery"
        ? galleryVideoRef.current
        : monitorVideoRef.current;
    if (videoEl && videoEl.srcObject !== stream) {
      videoEl.srcObject = stream;
      void videoEl.play().catch(() => {});
    }
  }, [camActiveFor, activeTab]);

  useEffect(() => stopCamera, [stopCamera]);

  const analyzeMutation = useMutation({
    mutationFn: visionGalleryApi.analyze,
    onSuccess: (res) => {
      void queryClient.invalidateQueries({ queryKey: ["vision-history"] });
      pushToast({
        title: "Image analyzed & saved",
        description: `${res.mode.toUpperCase()} (${res.source}) via ${res.provider}`,
        tone: "success",
      });
    },
  });

  const deleteAnalysisMutation = useMutation({
    mutationFn: visionGalleryApi.removeAnalysis,
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: ["vision-history"] });
      pushToast({
        title: "Capture deleted",
        description: "Removed image and analysis record.",
        tone: "success",
      });
    },
  });

  const enrollMutation = useMutation({
    mutationFn: visionGalleryApi.enrollFace,
    onSuccess: (created) => {
      setEnrollName("");
      setEnrollRole("");
      setEnrollConsent(false);
      setEnrollB64("");
      setEnrollPreview("");
      void queryClient.invalidateQueries({ queryKey: ["face-profiles"] });
      pushToast({
        title: "Face profile enrolled",
        description: `${created.name} added to recognition roster.`,
        tone: "success",
      });
    },
  });

  const deleteFaceMutation = useMutation({
    mutationFn: visionGalleryApi.removeFace,
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: ["face-profiles"] });
      pushToast({ title: "Face profile removed", tone: "success" });
    },
  });

  const scanMutation = useMutation({
    mutationFn: visionGalleryApi.scanFaces,
    onSuccess: (event) => {
      setLastScanResult(event);
      void queryClient.invalidateQueries({ queryKey: ["face-events"] });
    },
  });

  const deleteFaceEventMutation = useMutation({
    mutationFn: visionGalleryApi.removeFaceEvent,
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: ["face-events"] });
    },
  });

  const handleScanNow = useCallback(() => {
    if (scanMutation.isPending) return;
    if (camActiveFor === "monitor" && monitorVideoRef.current) {
      const frame = captureVideoFrame(monitorVideoRef.current);
      if (frame) {
        scanMutation.mutate({
          imageBase64: frame.base64,
          mimeType: frame.mimeType,
          source: "WEBCAM_MONITOR",
        });
        return;
      }
    }
    if (scanFallbackB64) {
      scanMutation.mutate({
        imageBase64: scanFallbackB64,
        mimeType: scanFallbackMime,
        source: "WEB_UPLOAD",
      });
    }
  }, [camActiveFor, scanFallbackB64, scanFallbackMime, scanMutation]);

  useEffect(() => {
    if (!autoScan || camActiveFor !== "monitor") return;
    const timer = window.setInterval(() => {
      handleScanNow();
    }, 5000);
    return () => window.clearInterval(timer);
  }, [autoScan, camActiveFor, handleScanNow]);

  async function handleFileSelect(
    e: ChangeEvent<HTMLInputElement>,
    target: "gallery" | "enroll" | "scanFallback"
  ) {
    const file = e.target.files?.[0];
    if (!file) return;
    const payload = await readFileAsImagePayload(file);
    if (target === "gallery") {
      setUploadB64(payload.base64);
      setUploadMime(payload.mimeType);
      setUploadPreview(payload.previewUrl);
    } else if (target === "enroll") {
      setEnrollB64(payload.base64);
      setEnrollMime(payload.mimeType);
      setEnrollPreview(payload.previewUrl);
    } else {
      setScanFallbackB64(payload.base64);
      setScanFallbackMime(payload.mimeType);
    }
  }

  function handleGallerySubmit(e: FormEvent) {
    e.preventDefault();
    if (!uploadB64) return;
    analyzeMutation.mutate({
      mode,
      prompt: prompt.trim() || undefined,
      imageBase64: uploadB64,
      mimeType: uploadMime,
      source: "WEB_UPLOAD",
    });
  }

  function handleCaptureAndAnalyze() {
    if (!galleryVideoRef.current) return;
    const frame = captureVideoFrame(galleryVideoRef.current);
    if (!frame) return;
    analyzeMutation.mutate({
      mode,
      prompt: prompt.trim() || undefined,
      imageBase64: frame.base64,
      mimeType: frame.mimeType,
      source: "WEBCAM",
    });
  }

  function handleEnrollSubmit(e: FormEvent) {
    e.preventDefault();
    if (!enrollName.trim() || !enrollB64) return;
    enrollMutation.mutate({
      name: enrollName.trim(),
      roleTag: enrollRole.trim() || undefined,
      consentGranted: enrollConsent,
      imageBase64: enrollB64,
      mimeType: enrollMime,
    });
  }

  function handleSnapPortraitForEnroll() {
    const videoEl =
      camActiveFor === "monitor"
        ? monitorVideoRef.current
        : galleryVideoRef.current;
    if (!videoEl) return;
    const frame = captureVideoFrame(videoEl);
    if (!frame) return;
    setEnrollB64(frame.base64);
    setEnrollMime(frame.mimeType);
    setEnrollPreview(frame.previewUrl);
  }

  const galleryItems = (historyQuery.data?.items ?? []).filter((item) => {
    if (sourceFilter === "ALL") return true;
    return item.source.toUpperCase() === sourceFilter;
  });

  const enrolledProfiles = facesQuery.data?.items ?? [];
  const faceEvents = faceEventsQuery.data?.items ?? [];

  const combinedError =
    historyQuery.error ??
    facesQuery.error ??
    faceEventsQuery.error ??
    analyzeMutation.error ??
    enrollMutation.error ??
    scanMutation.error ??
    deleteAnalysisMutation.error ??
    deleteFaceMutation.error;

  return (
    <div className="space-y-6">
      <div className="flex flex-col justify-between gap-3 sm:flex-row sm:items-center">
        <div>
          <h1 className="text-2xl font-semibold tracking-tight">
            Computer Vision &amp; Face Monitor
          </h1>
          <p className="mt-1 text-sm text-muted-foreground">
            Capture &amp; store analyzed images from Webcam, Web upload, or
            ESP32-S3 OV3660, and monitor Face Detection &amp; Recognition with
            explicit consent.
          </p>
        </div>
        <Button
          variant="outline"
          size="sm"
          onClick={() => {
            void historyQuery.refetch();
            void facesQuery.refetch();
            void faceEventsQuery.refetch();
          }}
        >
          <RefreshCw className="h-4 w-4" />
          Refresh All
        </Button>
      </div>

      {combinedError && <ProblemAlert error={combinedError} />}
      {cameraError && (
        <div
          role="alert"
          className="rounded-xl border border-amber-500/35 bg-amber-500/10 p-3 text-xs text-amber-900 dark:text-amber-200"
        >
          {cameraError}
        </div>
      )}

      <Tabs value={activeTab} onValueChange={setActiveTab}>
        <TabsList>
          <TabsTrigger value="gallery" className="gap-2">
            <ImageIcon className="h-4 w-4" />
            Capture &amp; Saved Gallery ({historyQuery.data?.items.length ?? 0})
          </TabsTrigger>
          <TabsTrigger value="face-monitor" className="gap-2">
            <ScanFace className="h-4 w-4" />
            Face Detection &amp; Recognition ({faceEvents.length})
          </TabsTrigger>
        </TabsList>

        {/* TAB 1: CAPTURE & SAVED GALLERY */}
        <TabsContent value="gallery" className="space-y-6">
          <div className="grid gap-6 lg:grid-cols-12">
            {/* Webcam Capture Card */}
            <Card className="lg:col-span-6">
              <CardHeader>
                <div className="flex items-center justify-between gap-2">
                  <div>
                    <CardTitle className="text-base">
                      Live Webcam Capture
                    </CardTitle>
                    <CardDescription>
                      Chụp ảnh trực tiếp từ camera máy tính để phân tích và lưu
                      vào thư viện.
                    </CardDescription>
                  </div>
                  {camActiveFor === "gallery" && (
                    <Badge variant="destructive">CAM ACTIVE</Badge>
                  )}
                </div>
              </CardHeader>
              <CardContent className="space-y-3">
                <div className="relative aspect-video w-full overflow-hidden rounded-xl border border-border bg-slate-950/80">
                  <video
                    ref={galleryVideoRef}
                    muted
                    playsInline
                    className={`h-full w-full object-cover ${
                      camActiveFor === "gallery" ? "block" : "hidden"
                    }`}
                  />
                  {camActiveFor !== "gallery" && (
                    <div className="flex h-full flex-col items-center justify-center gap-2 text-xs text-muted-foreground">
                      <Camera className="h-8 w-8 opacity-50" />
                      <span>Click &ldquo;Start Camera&rdquo; to preview webcam</span>
                    </div>
                  )}
                </div>
                <div className="flex flex-wrap items-center gap-2">
                  {camActiveFor === "gallery" ? (
                    <>
                      <Button
                        size="sm"
                        onClick={handleCaptureAndAnalyze}
                        disabled={analyzeMutation.isPending}
                      >
                        <Sparkles className="h-4 w-4" />
                        {analyzeMutation.isPending
                          ? "Analyzing..."
                          : "Capture & Analyze"}
                      </Button>
                      <Button
                        size="sm"
                        variant="outline"
                        onClick={stopCamera}
                      >
                        <CameraOff className="h-4 w-4" />
                        Stop Camera
                      </Button>
                    </>
                  ) : (
                    <Button
                      size="sm"
                      variant="outline"
                      onClick={() => void startCamera("gallery")}
                    >
                      <Camera className="h-4 w-4" />
                      Start Camera
                    </Button>
                  )}
                </div>
              </CardContent>
            </Card>

            {/* Upload & Analyze Card */}
            <Card className="lg:col-span-6">
              <CardHeader>
                <CardTitle className="text-base">
                  Upload Image &amp; Analysis Settings
                </CardTitle>
                <CardDescription>
                  Chọn chế độ phân tích cho cả ảnh upload lẫn ảnh chụp từ
                  Webcam.
                </CardDescription>
              </CardHeader>
              <CardContent>
                <form onSubmit={handleGallerySubmit} className="space-y-3">
                  <div className="grid gap-3 sm:grid-cols-2">
                    <div className="space-y-1">
                      <label
                        htmlFor="vision-mode-select"
                        className="text-xs font-medium"
                      >
                        Analysis Mode
                      </label>
                      <select
                        id="vision-mode-select"
                        value={mode}
                        onChange={(e) =>
                          setMode(e.target.value as VisionGalleryMode)
                        }
                        className="h-10 w-full rounded-lg border border-input bg-background px-3 text-sm"
                      >
                        {GALLERY_MODES.map((m) => (
                          <option key={m.value} value={m.value}>
                            {m.label}
                          </option>
                        ))}
                      </select>
                    </div>
                    <div className="space-y-1">
                      <label
                        htmlFor="vision-file-upload"
                        className="text-xs font-medium"
                      >
                        Upload PNG / JPEG / WEBP
                      </label>
                      <input
                        id="vision-file-upload"
                        type="file"
                        accept="image/png,image/jpeg,image/webp"
                        onChange={(e) => void handleFileSelect(e, "gallery")}
                        className="block w-full text-xs text-muted-foreground file:mr-2 file:rounded-md file:border file:border-input file:bg-card file:px-2.5 file:py-1.5 file:text-xs file:font-medium file:text-foreground"
                      />
                    </div>
                  </div>

                  <Input
                    value={prompt}
                    onChange={(e) => setPrompt(e.target.value)}
                    placeholder="Optional question / prompt (e.g. Mô tả bàn học...)"
                    aria-label="Vision prompt"
                  />

                  {uploadPreview && (
                    <img
                      src={uploadPreview}
                      alt="Selected upload preview"
                      className="h-28 w-auto rounded-lg border border-border object-cover"
                    />
                  )}

                  <Button
                    type="submit"
                    disabled={!uploadB64 || analyzeMutation.isPending}
                  >
                    <Upload className="h-4 w-4" />
                    {analyzeMutation.isPending
                      ? "Analyzing & Saving..."
                      : "Analyze & Save Upload"}
                  </Button>
                </form>
              </CardContent>
            </Card>
          </div>

          {/* Saved Gallery Grid */}
          <Card>
            <CardHeader className="flex flex-col justify-between gap-3 sm:flex-row sm:items-center">
              <div>
                <CardTitle className="text-base">
                  Saved Vision Gallery
                </CardTitle>
                <CardDescription>
                  Ảnh đã phân tích và lưu giữ từ Web Upload, Webcam và Robot
                  ESP32-S3 (`see`).
                </CardDescription>
              </div>
              <div className="flex flex-wrap gap-1.5">
                {(
                  [
                    { key: "ALL", label: "All" },
                    { key: "ROBOT_CAMERA", label: "Robot ESP32-S3" },
                    { key: "WEBCAM", label: "Webcam" },
                    { key: "WEB_UPLOAD", label: "Upload" },
                  ] as const
                ).map((f) => (
                  <button
                    key={f.key}
                    type="button"
                    onClick={() => setSourceFilter(f.key)}
                    className={`rounded-md border px-2.5 py-1 text-xs font-medium ${
                      sourceFilter === f.key
                        ? "border-primary bg-primary/15 text-primary"
                        : "border-border bg-card text-muted-foreground hover:text-foreground"
                    }`}
                  >
                    {f.label}
                  </button>
                ))}
              </div>
            </CardHeader>
            <CardContent>
              {historyQuery.isLoading ? (
                <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
                  <Skeleton className="h-60 w-full" />
                  <Skeleton className="h-60 w-full" />
                </div>
              ) : galleryItems.length === 0 ? (
                <p className="py-8 text-center text-sm text-muted-foreground">
                  No captured or analyzed images in this filter yet.
                </p>
              ) : (
                <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
                  {galleryItems.map((item) => {
                    const expanded = expandedTextId === item.id;
                    return (
                      <div
                        key={item.id}
                        className="flex flex-col justify-between overflow-hidden rounded-xl border border-border bg-card"
                      >
                        <div>
                          <div className="relative h-44 w-full bg-muted/30">
                            {item.hasImage && item.imageUrl ? (
                              <>
                                <AuthorizedImage
                                  src={item.imageUrl}
                                  alt={item.summary || "Captured image"}
                                  className="h-full w-full object-cover"
                                />
                                <button
                                  type="button"
                                  onClick={() => setLightboxItem(item)}
                                  aria-label={`Zoom image ${item.id}`}
                                  className="absolute right-2 top-2 rounded-md bg-slate-950/65 p-1.5 text-white hover:bg-slate-950"
                                >
                                  <Maximize2 className="h-3.5 w-3.5" />
                                </button>
                              </>
                            ) : (
                              <div className="flex h-full items-center justify-center text-xs text-muted-foreground">
                                Metadata only (no image file)
                              </div>
                            )}
                          </div>
                          <div className="space-y-2 p-3.5">
                            <div className="flex flex-wrap items-center gap-1.5">
                              <Badge>{item.mode.toUpperCase()}</Badge>
                              <Badge variant="outline">{item.source}</Badge>
                              {item.provider && (
                                <Badge variant="secondary">
                                  {item.provider}
                                </Badge>
                              )}
                            </div>
                            <p className="text-xs font-medium leading-relaxed text-foreground">
                              {item.summary}
                            </p>
                            {item.extractedText && (
                              <div>
                                <button
                                  type="button"
                                  onClick={() =>
                                    setExpandedTextId(
                                      expanded ? null : item.id
                                    )
                                  }
                                  className="inline-flex items-center gap-1 text-[11px] text-primary hover:underline"
                                >
                                  {expanded ? (
                                    <>
                                      <ChevronUp className="h-3 w-3" />
                                      Hide extracted text
                                    </>
                                  ) : (
                                    <>
                                      <ChevronDown className="h-3 w-3" />
                                      Show extracted text
                                    </>
                                  )}
                                </button>
                                {expanded && (
                                  <pre className="mt-1.5 max-h-32 overflow-y-auto whitespace-pre-wrap rounded bg-muted/50 p-2 text-[11px] text-muted-foreground">
                                    {item.extractedText}
                                  </pre>
                                )}
                              </div>
                            )}
                          </div>
                        </div>
                        <div className="flex items-center justify-between border-t border-border px-3.5 py-2 text-[11px] text-muted-foreground">
                          <span title={formatTimestamp(item.createdAt)}>
                            {formatRelativeTime(item.createdAt)}
                          </span>
                          <Button
                            variant="ghost"
                            size="sm"
                            aria-label={`Delete capture ${item.id}`}
                            onClick={() =>
                              deleteAnalysisMutation.mutate(item.id)
                            }
                            className="h-7 px-2 text-destructive hover:bg-destructive/10"
                          >
                            <Trash2 className="h-3.5 w-3.5" />
                          </Button>
                        </div>
                      </div>
                    );
                  })}
                </div>
              )}
            </CardContent>
          </Card>
        </TabsContent>

        {/* TAB 2: FACE DETECTION & RECOGNITION MONITOR */}
        <TabsContent value="face-monitor" className="space-y-6">
          <div className="grid gap-6 lg:grid-cols-12">
            {/* Live Monitor & Bounding Box Overlay */}
            <Card className="lg:col-span-7">
              <CardHeader>
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <div>
                    <CardTitle className="text-base">
                      Face Detection &amp; Recognition Monitor
                    </CardTitle>
                    <CardDescription>
                      Quét khuôn mặt theo yêu cầu hoặc tự động mỗi 5 giây và
                      đối chiếu với danh sách đã đăng ký.
                    </CardDescription>
                  </div>
                  <div className="flex items-center gap-2">
                    {camActiveFor === "monitor" && (
                      <Badge variant="destructive">CAM ACTIVE</Badge>
                    )}
                    {lastScanResult && (
                      <Badge variant="info">
                        {lastScanResult.faceCount} face(s)
                      </Badge>
                    )}
                  </div>
                </div>
              </CardHeader>
              <CardContent className="space-y-4">
                <div className="relative aspect-video w-full overflow-hidden rounded-xl border border-border bg-slate-950/85">
                  <video
                    ref={monitorVideoRef}
                    muted
                    playsInline
                    className={`h-full w-full object-cover ${
                      camActiveFor === "monitor" ? "block" : "hidden"
                    }`}
                  />
                  {camActiveFor !== "monitor" && lastScanResult?.imageUrl && (
                    <AuthorizedImage
                      src={lastScanResult.imageUrl}
                      alt="Latest face scan snapshot"
                      className="h-full w-full object-cover"
                    />
                  )}
                  {camActiveFor !== "monitor" && !lastScanResult?.imageUrl && (
                    <div className="flex h-full flex-col items-center justify-center gap-2 text-xs text-muted-foreground">
                      <ScanFace className="h-9 w-9 opacity-50" />
                      <span>
                        Start Webcam Monitor or upload a snapshot below to run
                        face scan
                      </span>
                    </div>
                  )}
                  <FaceBoundingOverlay
                    detections={lastScanResult?.detections ?? []}
                  />
                </div>

                <div className="flex flex-wrap items-center gap-2">
                  {camActiveFor === "monitor" ? (
                    <Button size="sm" variant="outline" onClick={stopCamera}>
                      <CameraOff className="h-4 w-4" />
                      Stop Camera
                    </Button>
                  ) : (
                    <Button
                      size="sm"
                      variant="outline"
                      onClick={() => void startCamera("monitor")}
                    >
                      <Camera className="h-4 w-4" />
                      Start Monitor Camera
                    </Button>
                  )}

                  <Button
                    size="sm"
                    onClick={handleScanNow}
                    disabled={
                      scanMutation.isPending ||
                      (camActiveFor !== "monitor" && !scanFallbackB64)
                    }
                  >
                    <Eye className="h-4 w-4" />
                    {scanMutation.isPending ? "Scanning..." : "Scan Now"}
                  </Button>

                  <label className="inline-flex cursor-pointer items-center gap-1.5 rounded-md border border-border px-2.5 py-1.5 text-xs">
                    <input
                      type="checkbox"
                      checked={autoScan}
                      disabled={camActiveFor !== "monitor"}
                      onChange={(e) => setAutoScan(e.target.checked)}
                    />
                    <span>Auto-Scan 5s</span>
                  </label>
                </div>

                <div className="flex flex-wrap items-center gap-2 rounded-lg border border-dashed border-border p-2.5 text-xs">
                  <span className="text-muted-foreground">
                    Hoặc chọn ảnh tĩnh để test quét khuôn mặt:
                  </span>
                  <input
                    type="file"
                    accept="image/png,image/jpeg,image/webp"
                    aria-label="Upload snapshot for face scan"
                    onChange={(e) => void handleFileSelect(e, "scanFallback")}
                    className="text-xs text-muted-foreground"
                  />
                </div>

                {lastScanResult && (
                  <div className="rounded-lg border border-border bg-muted/35 p-3 text-xs">
                    <div className="flex flex-wrap items-center gap-1.5">
                      <span className="font-semibold text-foreground">
                        Latest Scan:
                      </span>
                      {lastScanResult.recognizedNames.length > 0 ? (
                        lastScanResult.recognizedNames.map((n) => (
                          <Badge key={n} variant="success">
                            {n}
                          </Badge>
                        ))
                      ) : (
                        <Badge variant="warning">Unknown / Unmatched</Badge>
                      )}
                    </div>
                    {lastScanResult.summary && (
                      <p className="mt-1 text-muted-foreground">
                        {lastScanResult.summary}
                      </p>
                    )}
                  </div>
                )}
              </CardContent>
            </Card>

            {/* Enroll Face Profile Form & Roster */}
            <Card className="lg:col-span-5">
              <CardHeader>
                <CardTitle className="text-base">
                  Enrolled Faces (Consent-First)
                </CardTitle>
                <CardDescription>
                  Đăng ký gương mặt quen thuộc để AI nhận diện trong Monitor và
                  sự kiện từ ESP32-S3.
                </CardDescription>
              </CardHeader>
              <CardContent className="space-y-4">
                <form onSubmit={handleEnrollSubmit} className="space-y-3">
                  <div className="grid gap-2 sm:grid-cols-2">
                    <Input
                      value={enrollName}
                      onChange={(e) => setEnrollName(e.target.value)}
                      placeholder="Person name (e.g. Hoàng)"
                      aria-label="Face profile name"
                      required
                    />
                    <Input
                      value={enrollRole}
                      onChange={(e) => setEnrollRole(e.target.value)}
                      placeholder="Role / tag (e.g. Owner)"
                      aria-label="Face profile role"
                    />
                  </div>

                  <div className="flex flex-wrap items-center gap-2">
                    <input
                      type="file"
                      accept="image/png,image/jpeg,image/webp"
                      aria-label="Upload portrait for face enrollment"
                      onChange={(e) => void handleFileSelect(e, "enroll")}
                      className="text-xs text-muted-foreground file:mr-2 file:rounded-md file:border file:border-input file:bg-card file:px-2 file:py-1 file:text-xs"
                    />
                    {camActiveFor && (
                      <Button
                        type="button"
                        size="sm"
                        variant="outline"
                        onClick={handleSnapPortraitForEnroll}
                      >
                        <Camera className="h-3.5 w-3.5" />
                        Snap from Cam
                      </Button>
                    )}
                  </div>

                  {enrollPreview && (
                    <img
                      src={enrollPreview}
                      alt="Face enrollment preview"
                      className="h-20 w-20 rounded-lg border border-border object-cover"
                    />
                  )}

                  <label className="flex items-start gap-2 rounded-lg border border-border bg-muted/30 p-2.5 text-xs">
                    <input
                      type="checkbox"
                      checked={enrollConsent}
                      onChange={(e) => setEnrollConsent(e.target.checked)}
                      aria-label="Confirm biometric face consent"
                      className="mt-0.5"
                    />
                    <span className="text-muted-foreground">
                      <ShieldCheck className="mr-1 inline h-3.5 w-3.5 text-primary" />
                      Tôi đồng ý lưu ảnh khuôn mặt này cho nhận diện trong
                      không gian làm việc cá nhân (có thể xóa bất kỳ lúc nào).
                    </span>
                  </label>

                  <Button
                    type="submit"
                    className="w-full"
                    disabled={
                      !enrollName.trim() ||
                      !enrollB64 ||
                      !enrollConsent ||
                      enrollMutation.isPending
                    }
                  >
                    <UserPlus className="h-4 w-4" />
                    {enrollMutation.isPending
                      ? "Enrolling..."
                      : "Enroll Face Profile"}
                  </Button>
                </form>

                <div className="space-y-2 border-t border-border pt-3">
                  <p className="text-xs font-semibold uppercase tracking-wider text-muted-foreground">
                    Registered Roster ({enrolledProfiles.length})
                  </p>
                  {enrolledProfiles.length === 0 ? (
                    <p className="text-xs text-muted-foreground">
                      No face profiles enrolled yet.
                    </p>
                  ) : (
                    <ul className="space-y-2">
                      {enrolledProfiles.map((profile) => (
                        <li
                          key={profile.id}
                          className="flex items-center justify-between gap-2 rounded-lg border border-border p-2"
                        >
                          <div className="flex items-center gap-2.5">
                            <AuthorizedImage
                              src={profile.imageUrl}
                              alt={profile.name}
                              className="h-10 w-10 rounded-lg object-cover"
                            />
                            <div>
                              <p className="text-sm font-medium text-foreground">
                                {profile.name}
                              </p>
                              <p className="text-[11px] text-muted-foreground">
                                {profile.roleTag || "Member"}
                              </p>
                            </div>
                          </div>
                          <Button
                            variant="ghost"
                            size="sm"
                            aria-label={`Delete face profile ${profile.name}`}
                            onClick={() =>
                              deleteFaceMutation.mutate(profile.id)
                            }
                            className="text-destructive hover:bg-destructive/10"
                          >
                            <Trash2 className="h-3.5 w-3.5" />
                          </Button>
                        </li>
                      ))}
                    </ul>
                  )}
                </div>
              </CardContent>
            </Card>
          </div>

          {/* Face Events Log */}
          <Card>
            <CardHeader>
              <CardTitle className="text-base">
                Face Detection &amp; Recognition Events
              </CardTitle>
              <CardDescription>
                Lịch sử quét khuôn mặt từ Webcam Monitor và robot ESP32-S3
                ESP-WHO (`POST /api/v1/robots/face-event`).
              </CardDescription>
            </CardHeader>
            <CardContent>
              {faceEvents.length === 0 ? (
                <p className="py-6 text-center text-sm text-muted-foreground">
                  No face monitor events recorded yet.
                </p>
              ) : (
                <ul className="divide-y divide-border">
                  {faceEvents.map((ev) => (
                    <li
                      key={ev.id}
                      className="flex flex-col justify-between gap-3 py-3 sm:flex-row sm:items-center"
                    >
                      <div className="flex items-center gap-3">
                        {ev.hasImage && ev.imageUrl ? (
                          <AuthorizedImage
                            src={ev.imageUrl}
                            alt={`Face event ${ev.id}`}
                            className="h-14 w-20 shrink-0 rounded-lg border border-border object-cover"
                          />
                        ) : (
                          <div className="flex h-14 w-20 shrink-0 items-center justify-center rounded-lg border border-border bg-muted/40">
                            <ScanFace className="h-5 w-5 text-muted-foreground" />
                          </div>
                        )}
                        <div className="space-y-1">
                          <div className="flex flex-wrap items-center gap-1.5">
                            <Badge variant="outline">{ev.source}</Badge>
                            <Badge variant="secondary">
                              {ev.faceCount} face(s)
                            </Badge>
                            {ev.recognizedNames.length > 0 ? (
                              ev.recognizedNames.map((n) => (
                                <Badge key={n} variant="success">
                                  {n}
                                </Badge>
                              ))
                            ) : (
                              <Badge variant="warning">Unknown</Badge>
                            )}
                          </div>
                          {ev.summary && (
                            <p className="text-xs text-muted-foreground">
                              {ev.summary}
                            </p>
                          )}
                        </div>
                      </div>
                      <div className="flex items-center gap-2">
                        <span className="text-xs text-muted-foreground tabular-nums">
                          {formatTimestamp(ev.createdAt)}
                        </span>
                        <Button
                          variant="ghost"
                          size="sm"
                          aria-label={`Delete face event ${ev.id}`}
                          onClick={() => deleteFaceEventMutation.mutate(ev.id)}
                          className="text-destructive hover:bg-destructive/10"
                        >
                          <Trash2 className="h-3.5 w-3.5" />
                        </Button>
                      </div>
                    </li>
                  ))}
                </ul>
              )}
            </CardContent>
          </Card>
        </TabsContent>
      </Tabs>

      {/* Lightbox Modal for Gallery Captures */}
      <Dialog
        open={Boolean(lightboxItem)}
        onOpenChange={(open) => {
          if (!open) setLightboxItem(null);
        }}
        title={lightboxItem?.mode.toUpperCase() ?? "Image"}
        description={lightboxItem?.summary}
        className="max-w-3xl"
      >
        {lightboxItem?.imageUrl && (
          <div className="space-y-3">
            <AuthorizedImage
              src={lightboxItem.imageUrl}
              alt={lightboxItem.summary}
              className="max-h-[65vh] w-full rounded-xl border border-border object-contain bg-slate-950"
            />
            {lightboxItem.extractedText && (
              <pre className="max-h-40 overflow-y-auto whitespace-pre-wrap rounded-lg bg-muted/50 p-3 text-xs">
                {lightboxItem.extractedText}
              </pre>
            )}
          </div>
        )}
      </Dialog>
    </div>
  );
}
