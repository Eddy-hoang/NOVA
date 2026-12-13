import { apiRequest } from "@/lib/api";

export interface FirmwareReleaseDto {
  id: string;
  version: string;
  channel: string;
  sha256: string;
  binarySizeBytes: number;
  downloadUrl: string;
  releaseNotes: string;
  rollbackAllowed: boolean;
  status: "STAGED" | "RELEASED" | "ROLLED_BACK" | string;
  createdAt: string;
  updatedAt: string;
}

export const otaApi = {
  listReleases: () =>
    apiRequest<{ items: FirmwareReleaseDto[] }>("/ota/releases"),
  stageRelease: (payload: {
    version: string;
    channel?: string;
    sha256: string;
    binarySizeBytes: number;
    downloadUrl: string;
    releaseNotes?: string;
  }) =>
    apiRequest<FirmwareReleaseDto>("/ota/releases", {
      method: "POST",
      body: payload,
    }),
  rollbackRelease: (releaseId: string) =>
    apiRequest<FirmwareReleaseDto>(`/ota/releases/${releaseId}/rollback`, {
      method: "POST",
    }),
};
