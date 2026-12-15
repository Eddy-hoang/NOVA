import { apiRequest } from "@/lib/api";

export type VisionGalleryMode =
  | "ocr"
  | "describe"
  | "explain"
  | "solve"
  | "summarize";

export interface VisionGalleryItemDto {
  id: string;
  mode: string;
  prompt: string | null;
  mimeType: string;
  extractedText: string;
  summary: string;
  provider: string;
  model: string | null;
  simulated: boolean | null;
  latencyMs: number | null;
  source: string;
  robotId: string | null;
  hasImage: boolean;
  imageUrl: string | null;
  createdAt: string;
}

export interface FaceProfileDto {
  id: string;
  name: string;
  roleTag: string | null;
  consentGranted: boolean;
  mimeType: string;
  imageUrl: string;
  createdAt: string;
}

export interface DetectedFaceDto {
  x: number;
  y: number;
  w: number;
  h: number;
  score: number;
  matchedProfileId: string | null;
  matchedName: string | null;
  confidence: number | null;
  expression: string | null;
}

export interface FaceEventDto {
  id: string;
  robotId: string | null;
  source: string;
  faceCount: number;
  recognizedNames: string[];
  detections: DetectedFaceDto[];
  summary: string | null;
  hasImage: boolean;
  imageUrl: string | null;
  provider: string | null;
  createdAt: string;
}

export const visionGalleryApi = {
  analyze: (payload: {
    mode: VisionGalleryMode;
    prompt?: string;
    imageBase64: string;
    mimeType: string;
    source?: string;
  }) =>
    apiRequest<VisionGalleryItemDto>("/vision/analyze", {
      method: "POST",
      body: payload,
    }),

  history: () => apiRequest<{ items: VisionGalleryItemDto[] }>("/vision/history"),

  removeAnalysis: (analysisId: string) =>
    apiRequest<void>(`/vision/${analysisId}`, { method: "DELETE" }),

  listFaces: () => apiRequest<{ items: FaceProfileDto[] }>("/vision/faces"),

  enrollFace: (payload: {
    name: string;
    roleTag?: string;
    consentGranted: boolean;
    imageBase64: string;
    mimeType: string;
  }) =>
    apiRequest<FaceProfileDto>("/vision/faces", {
      method: "POST",
      body: payload,
    }),

  removeFace: (profileId: string) =>
    apiRequest<void>(`/vision/faces/${profileId}`, { method: "DELETE" }),

  scanFaces: (payload: {
    imageBase64: string;
    mimeType: string;
    source?: string;
  }) =>
    apiRequest<FaceEventDto>("/vision/face-monitor/scan", {
      method: "POST",
      body: payload,
    }),

  listFaceEvents: () =>
    apiRequest<{ items: FaceEventDto[] }>("/vision/face-monitor/events"),

  removeFaceEvent: (eventId: string) =>
    apiRequest<void>(`/vision/face-monitor/events/${eventId}`, {
      method: "DELETE",
    }),
};
