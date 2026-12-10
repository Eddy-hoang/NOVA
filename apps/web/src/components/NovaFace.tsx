import { type RobotEmotion } from "@/lib/types";
import { cn } from "@/lib/utils";

export interface NovaFaceProps {
  emotion: RobotEmotion | string;
  size?: number;
  micActive?: boolean;
  camActive?: boolean;
  className?: string;
}

const KNOWN_EMOTIONS = new Set<string>([
  "IDLE",
  "LISTENING",
  "THINKING",
  "SPEAKING",
  "HAPPY",
  "SAD",
  "SURPRISED",
  "SLEEPING",
  "ERROR",
]);

function normalizeEmotion(raw: string): RobotEmotion {
  const upper = raw.toUpperCase();
  return (KNOWN_EMOTIONS.has(upper) ? upper : "IDLE") as RobotEmotion;
}

const ACCENT_BY_EMOTION: Record<RobotEmotion, string> = {
  IDLE: "#38BDF8",
  LISTENING: "#22D3EE",
  THINKING: "#818CF8",
  SPEAKING: "#34D399",
  HAPPY: "#38BDF8",
  SAD: "#60A5FA",
  SURPRISED: "#FBBF24",
  SLEEPING: "#94A3B8",
  ERROR: "#FB7185",
};

/**
 * Clean geometric SVG 9-emotion NOVA face matching the Phase 4 firmware
 * emotion palette (IDLE, LISTENING, THINKING, SPEAKING, HAPPY, SAD,
 * SURPRISED, SLEEPING, ERROR) plus optional privacy indicators.
 */
export function NovaFace({
  emotion,
  size = 160,
  micActive = false,
  camActive = false,
  className,
}: NovaFaceProps) {
  const normalized = normalizeEmotion(emotion);
  const accent = ACCENT_BY_EMOTION[normalized];

  return (
    <svg
      width={size}
      height={size}
      viewBox="0 0 240 240"
      role="img"
      aria-label={`NOVA robot expression: ${normalized}`}
      data-emotion={normalized}
      className={cn("select-none", className)}
    >
      {/* Outer chassis bezel */}
      <rect
        x="8"
        y="8"
        width="224"
        height="224"
        rx="44"
        fill="#0B1220"
        stroke="#1E293B"
        strokeWidth="4"
      />
      {/* Subtle inner screen frame */}
      <rect
        x="18"
        y="18"
        width="204"
        height="204"
        rx="36"
        fill="#0F172A"
        stroke={accent}
        strokeOpacity="0.28"
        strokeWidth="2"
      />

      {/* Privacy badges (mic / cam) matching Phase 4 firmware overlay */}
      {micActive && (
        <g aria-label="Microphone active">
          <circle cx="42" cy="40" r="6" fill="#22C55E" />
          <text
            x="53"
            y="44"
            fill="#94A3B8"
            fontSize="10"
            fontFamily="monospace"
          >
            MIC
          </text>
        </g>
      )}
      {camActive && (
        <g aria-label="Camera active">
          <circle cx="198" cy="40" r="6" fill="#F59E0B" />
          <text
            x="166"
            y="44"
            fill="#94A3B8"
            fontSize="10"
            fontFamily="monospace"
          >
            CAM
          </text>
        </g>
      )}

      {/* Eyes */}
      {normalized === "IDLE" && (
        <g fill={accent}>
          <rect x="64" y="88" width="32" height="42" rx="14" />
          <rect x="144" y="88" width="32" height="42" rx="14" />
          <circle cx="84" cy="100" r="5" fill="#E0F2FE" />
          <circle cx="164" cy="100" r="5" fill="#E0F2FE" />
        </g>
      )}

      {normalized === "LISTENING" && (
        <g>
          <circle cx="80" cy="108" r="22" fill={accent} />
          <circle cx="160" cy="108" r="22" fill={accent} />
          <circle
            cx="80"
            cy="108"
            r="30"
            fill="none"
            stroke={accent}
            strokeOpacity="0.4"
            strokeWidth="2.5"
          />
          <circle
            cx="160"
            cy="108"
            r="30"
            fill="none"
            stroke={accent}
            strokeOpacity="0.4"
            strokeWidth="2.5"
          />
        </g>
      )}

      {normalized === "THINKING" && (
        <g fill={accent}>
          <rect x="64" y="96" width="32" height="28" rx="12" />
          <rect x="144" y="88" width="32" height="36" rx="12" />
          <circle cx="102" cy="172" r="5" opacity="0.45" />
          <circle cx="120" cy="172" r="5" opacity="0.75" />
          <circle cx="138" cy="172" r="5" />
        </g>
      )}

      {normalized === "SPEAKING" && (
        <g fill={accent}>
          <rect x="64" y="88" width="32" height="38" rx="14" />
          <rect x="144" y="88" width="32" height="38" rx="14" />
          {/* Audio equalizer mouth */}
          <rect x="92" y="160" width="8" height="18" rx="4" />
          <rect x="106" y="152" width="8" height="34" rx="4" />
          <rect x="120" y="156" width="8" height="26" rx="4" />
          <rect x="134" y="160" width="8" height="18" rx="4" />
        </g>
      )}

      {normalized === "HAPPY" && (
        <g
          fill="none"
          stroke={accent}
          strokeWidth="8"
          strokeLinecap="round"
        >
          <path d="M 62 114 Q 80 86 98 114" />
          <path d="M 142 114 Q 160 86 178 114" />
          <path d="M 94 156 Q 120 178 146 156" strokeWidth="6" />
        </g>
      )}

      {normalized === "SAD" && (
        <g
          fill="none"
          stroke={accent}
          strokeWidth="7"
          strokeLinecap="round"
        >
          <path d="M 62 106 Q 80 120 98 112" />
          <path d="M 142 112 Q 160 120 178 106" />
          <path d="M 96 170 Q 120 152 144 170" strokeWidth="6" />
        </g>
      )}

      {normalized === "SURPRISED" && (
        <g>
          <circle
            cx="80"
            cy="104"
            r="22"
            fill="none"
            stroke={accent}
            strokeWidth="7"
          />
          <circle
            cx="160"
            cy="104"
            r="22"
            fill="none"
            stroke={accent}
            strokeWidth="7"
          />
          <circle cx="80" cy="104" r="7" fill={accent} />
          <circle cx="160" cy="104" r="7" fill={accent} />
          <circle
            cx="120"
            cy="166"
            r="12"
            fill="none"
            stroke={accent}
            strokeWidth="6"
          />
        </g>
      )}

      {normalized === "SLEEPING" && (
        <g
          fill="none"
          stroke={accent}
          strokeWidth="7"
          strokeLinecap="round"
        >
          <path d="M 62 114 Q 80 126 98 114" />
          <path d="M 142 114 Q 160 126 178 114" />
          <text
            x="166"
            y="78"
            fill={accent}
            stroke="none"
            fontSize="20"
            fontWeight="700"
            fontFamily="monospace"
          >
            zZ
          </text>
        </g>
      )}

      {normalized === "ERROR" && (
        <g
          fill="none"
          stroke={accent}
          strokeWidth="8"
          strokeLinecap="round"
        >
          <path d="M 66 94 L 94 122 M 94 94 L 66 122" />
          <path d="M 146 94 L 174 122 M 174 94 L 146 122" />
          <path d="M 92 168 L 106 158 L 120 168 L 134 158 L 148 168" strokeWidth="5" />
        </g>
      )}

      {/* Default subtle smile for IDLE and LISTENING */}
      {(normalized === "IDLE" || normalized === "LISTENING") && (
        <path
          d="M 102 162 Q 120 172 138 162"
          fill="none"
          stroke={accent}
          strokeWidth="5"
          strokeLinecap="round"
          opacity="0.85"
        />
      )}
    </svg>
  );
}
