import { useEffect, useState } from "react";
import { ImageOff } from "lucide-react";
import { fetchAuthorizedBlobUrl } from "@/lib/api";

export interface AuthorizedImageProps {
  src: string | null | undefined;
  alt: string;
  className?: string;
}

/**
 * Fetches protected binary image endpoints with the in-memory Bearer token and manages
 * object URL lifecycles cleanly without exposing tokens in query parameters.
 */
export function AuthorizedImage({ src, alt, className }: AuthorizedImageProps) {
  const [blobUrl, setBlobUrl] = useState<string | null>(null);
  const [failed, setFailed] = useState(false);

  useEffect(() => {
    if (!src) {
      setBlobUrl(null);
      setFailed(false);
      return;
    }

    const controller = new AbortController();
    let activeUrl: string | null = null;
    setFailed(false);

    void fetchAuthorizedBlobUrl(src, controller.signal)
      .then((url) => {
        if (controller.signal.aborted) {
          URL.revokeObjectURL(url);
          return;
        }
        activeUrl = url;
        setBlobUrl(url);
      })
      .catch(() => {
        if (!controller.signal.aborted) {
          setFailed(true);
        }
      });

    return () => {
      controller.abort();
      if (activeUrl) {
        URL.revokeObjectURL(activeUrl);
      }
    };
  }, [src]);

  if (!src || failed) {
    return (
      <div
        className={`flex items-center justify-center bg-muted/40 text-muted-foreground ${className ?? ""}`}
        aria-label={alt}
      >
        <ImageOff className="h-5 w-5 opacity-60" />
      </div>
    );
  }

  if (!blobUrl) {
    return (
      <div
        className={`animate-pulse bg-muted/50 ${className ?? ""}`}
        aria-label={alt}
      />
    );
  }

  return <img src={blobUrl} alt={alt} className={className} />;
}
