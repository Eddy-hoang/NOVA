export const TARGET_SAMPLE_RATE_HZ = 16000;
export const TARGET_CHANNELS = 1;
export const TARGET_BITS_PER_SAMPLE = 16;

export interface RecordedWavResult {
  wavBytes: Uint8Array;
  audioBase64: string;
  durationMs: number;
  sampleRateHz: 16000;
  channels: 1;
}

/**
 * Downsamples Float32 mono audio to 16,000 Hz using linear interpolation.
 */
export function downsampleTo16k(
  samples: Float32Array,
  sourceSampleRate: number
): Float32Array {
  if (samples.length === 0) return new Float32Array(0);
  if (sourceSampleRate === TARGET_SAMPLE_RATE_HZ) {
    return new Float32Array(samples);
  }
  const ratio = sourceSampleRate / TARGET_SAMPLE_RATE_HZ;
  const targetLength = Math.max(1, Math.round(samples.length / ratio));
  const output = new Float32Array(targetLength);

  for (let i = 0; i < targetLength; i++) {
    const srcIndex = i * ratio;
    const low = Math.floor(srcIndex);
    const high = Math.min(low + 1, samples.length - 1);
    const frac = srcIndex - low;
    output[i] = samples[low] * (1 - frac) + samples[high] * frac;
  }
  return output;
}

function writeAscii(view: DataView, offset: number, text: string): void {
  for (let i = 0; i < text.length; i++) {
    view.setUint8(offset + i, text.charCodeAt(i));
  }
}

/**
 * Encodes Float32 mono PCM into a standards-compliant 44-byte header
 * 16 kHz, mono, 16-bit signed little-endian RIFF/WAVE buffer.
 */
export function encodeWav16kMono(
  samples: Float32Array,
  sourceSampleRate: number
): Uint8Array {
  const resampled = downsampleTo16k(samples, sourceSampleRate);
  const dataByteLength = resampled.length * 2;
  const totalBytes = 44 + dataByteLength;
  const buffer = new ArrayBuffer(totalBytes);
  const view = new DataView(buffer);

  // RIFF chunk descriptor
  writeAscii(view, 0, "RIFF");
  view.setUint32(4, 36 + dataByteLength, true);
  writeAscii(view, 8, "WAVE");

  // fmt sub-chunk
  writeAscii(view, 12, "fmt ");
  view.setUint32(16, 16, true); // PCM subchunk size
  view.setUint16(20, 1, true); // AudioFormat = 1 (PCM)
  view.setUint16(22, TARGET_CHANNELS, true);
  view.setUint32(24, TARGET_SAMPLE_RATE_HZ, true);
  view.setUint32(
    28,
    TARGET_SAMPLE_RATE_HZ * TARGET_CHANNELS * (TARGET_BITS_PER_SAMPLE / 8),
    true
  ); // ByteRate = 32000
  view.setUint16(32, TARGET_CHANNELS * (TARGET_BITS_PER_SAMPLE / 8), true); // BlockAlign = 2
  view.setUint16(34, TARGET_BITS_PER_SAMPLE, true); // BitsPerSample = 16

  // data sub-chunk
  writeAscii(view, 36, "data");
  view.setUint32(40, dataByteLength, true);

  let offset = 44;
  for (let i = 0; i < resampled.length; i++) {
    const clamped = Math.max(-1, Math.min(1, resampled[i]));
    const int16 = clamped < 0 ? Math.round(clamped * 0x8000) : Math.round(clamped * 0x7fff);
    view.setInt16(offset, int16, true);
    offset += 2;
  }

  return new Uint8Array(buffer);
}

export function uint8ArrayToBase64(bytes: Uint8Array): string {
  const chunkSize = 0x8000;
  const parts: string[] = [];
  for (let i = 0; i < bytes.length; i += chunkSize) {
    const slice = bytes.subarray(i, i + chunkSize);
    parts.push(String.fromCharCode(...slice));
  }
  return btoa(parts.join(""));
}

export interface WavRecorderController {
  start: () => Promise<void>;
  stop: () => Promise<RecordedWavResult>;
  cancel: () => void;
}

export function createWavRecorder(): WavRecorderController {
  let stream: MediaStream | null = null;
  let audioCtx: AudioContext | null = null;
  let sourceNode: MediaStreamAudioSourceNode | null = null;
  let processorNode: ScriptProcessorNode | null = null;
  let chunks: Float32Array[] = [];
  let sourceRate = 48000;

  function cleanup() {
    if (processorNode) {
      processorNode.disconnect();
      processorNode.onaudioprocess = null;
      processorNode = null;
    }
    if (sourceNode) {
      sourceNode.disconnect();
      sourceNode = null;
    }
    if (stream) {
      stream.getTracks().forEach((t) => t.stop());
      stream = null;
    }
    if (audioCtx) {
      void audioCtx.close().catch(() => undefined);
      audioCtx = null;
    }
  }

  return {
    async start() {
      if (
        typeof navigator === "undefined" ||
        !navigator.mediaDevices?.getUserMedia
      ) {
        throw new Error(
          "Microphone capture is not supported in this browser context."
        );
      }
      chunks = [];
      stream = await navigator.mediaDevices.getUserMedia({
        audio: {
          channelCount: 1,
          echoCancellation: true,
          noiseSuppression: true,
        },
      });
      const AudioCtx =
        window.AudioContext ||
        (window as unknown as { webkitAudioContext: typeof AudioContext })
          .webkitAudioContext;
      audioCtx = new AudioCtx();
      sourceRate = audioCtx.sampleRate || 48000;
      sourceNode = audioCtx.createMediaStreamSource(stream);
      processorNode = audioCtx.createScriptProcessor(4096, 1, 1);

      processorNode.onaudioprocess = (ev) => {
        const input = ev.inputBuffer.getChannelData(0);
        chunks.push(new Float32Array(input));
      };

      sourceNode.connect(processorNode);
      processorNode.connect(audioCtx.destination);
    },

    async stop(): Promise<RecordedWavResult> {
      const capturedChunks = chunks;
      const rate = sourceRate;
      chunks = [];
      cleanup();

      const totalLength = capturedChunks.reduce((acc, c) => acc + c.length, 0);
      const merged = new Float32Array(totalLength);
      let pos = 0;
      for (const chunk of capturedChunks) {
        merged.set(chunk, pos);
        pos += chunk.length;
      }

      const wavBytes = encodeWav16kMono(merged, rate);
      const sampleCount16k = (wavBytes.byteLength - 44) / 2;
      const durationMs = Math.round((sampleCount16k / TARGET_SAMPLE_RATE_HZ) * 1000);

      return {
        wavBytes,
        audioBase64: uint8ArrayToBase64(wavBytes),
        durationMs,
        sampleRateHz: 16000,
        channels: 1,
      };
    },

    cancel() {
      chunks = [];
      cleanup();
    },
  };
}
