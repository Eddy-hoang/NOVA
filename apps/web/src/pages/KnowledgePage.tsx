import { useState, type ChangeEvent, type FormEvent } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import {
  BookOpen,
  Brain,
  Eye,
  FileText,
  Search,
  ShieldCheck,
  Trash2,
  Upload,
} from "lucide-react";
import {
  knowledgeApi,
  memoryApi,
  visionApi,
  type KnowledgeQueryResponse,
  type VisionAnalysisDto,
  type VisionMode,
} from "@/api/learningApi";
import { Badge } from "@/components/ui/Badge";
import { Button } from "@/components/ui/Button";
import {
  Card,
  CardContent,
  CardDescription,
  CardHeader,
  CardTitle,
} from "@/components/ui/Card";
import { Input } from "@/components/ui/Input";
import { ProblemAlert } from "@/components/ui/ProblemAlert";
import { Tabs, TabsContent, TabsList, TabsTrigger } from "@/components/ui/Tabs";
import { useToast } from "@/components/ui/Toaster";

export function KnowledgePage() {
  const queryClient = useQueryClient();
  const { pushToast } = useToast();
  const [activeTab, setActiveTab] = useState("rag");

  // Knowledge Base & RAG state
  const [docTitle, setDocTitle] = useState("");
  const [docContent, setDocContent] = useState("");
  const [ragQuery, setRagQuery] = useState("");
  const [ragResult, setRagResult] = useState<KnowledgeQueryResponse | null>(
    null
  );

  // Consented Memory state
  const [memCategory, setMemCategory] = useState("STUDY_GOAL");
  const [memContent, setMemContent] = useState("");
  const [memConsent, setMemConsent] = useState(false);

  // Vision/OCR state
  const [visionMode, setVisionMode] = useState<VisionMode>("OCR");
  const [visionPrompt, setVisionPrompt] = useState("");
  const [imageBase64, setImageBase64] = useState("");
  const [imageMime, setImageMime] = useState("image/png");
  const [imageName, setImageName] = useState("");
  const [visionResult, setVisionResult] = useState<VisionAnalysisDto | null>(
    null
  );

  const docsQuery = useQuery({
    queryKey: ["knowledge-documents"],
    queryFn: knowledgeApi.listDocuments,
  });

  const memoryQuery = useQuery({
    queryKey: ["memory-items"],
    queryFn: memoryApi.list,
  });

  const visionHistoryQuery = useQuery({
    queryKey: ["vision-history"],
    queryFn: visionApi.history,
  });

  const createDocMutation = useMutation({
    mutationFn: knowledgeApi.createDocument,
    onSuccess: (doc) => {
      queryClient.invalidateQueries({ queryKey: ["knowledge-documents"] });
      queryClient.invalidateQueries({ queryKey: ["learning-analytics"] });
      setDocTitle("");
      setDocContent("");
      pushToast({
        title: "Document indexed",
        description: `"${doc.title}" split into ${doc.chunkCount} chunks.`,
        tone: "success",
      });
    },
  });

  const deleteDocMutation = useMutation({
    mutationFn: knowledgeApi.deleteDocument,
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ["knowledge-documents"] });
      queryClient.invalidateQueries({ queryKey: ["learning-analytics"] });
      pushToast({ title: "Document deleted", tone: "success" });
    },
  });

  const ragQueryMutation = useMutation({
    mutationFn: knowledgeApi.query,
    onSuccess: (res) => setRagResult(res),
  });

  const createMemMutation = useMutation({
    mutationFn: memoryApi.create,
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ["memory-items"] });
      queryClient.invalidateQueries({ queryKey: ["learning-analytics"] });
      setMemContent("");
      setMemConsent(false);
      pushToast({
        title: "Memory saved with explicit consent",
        tone: "success",
      });
    },
  });

  const deleteMemMutation = useMutation({
    mutationFn: memoryApi.remove,
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ["memory-items"] });
      queryClient.invalidateQueries({ queryKey: ["learning-analytics"] });
      pushToast({ title: "Memory deleted", tone: "success" });
    },
  });

  const visionMutation = useMutation({
    mutationFn: visionApi.analyze,
    onSuccess: (res) => {
      setVisionResult(res);
      queryClient.invalidateQueries({ queryKey: ["vision-history"] });
      pushToast({
        title: "Image analyzed",
        description: `${res.mode} via ${res.provider}`,
        tone: "success",
      });
    },
  });

  function handleDocSubmit(e: FormEvent) {
    e.preventDefault();
    if (!docTitle.trim() || !docContent.trim()) return;
    createDocMutation.mutate({
      title: docTitle.trim(),
      content: docContent.trim(),
      sourceType: "TEXT",
    });
  }

  function handleRagSubmit(e: FormEvent) {
    e.preventDefault();
    if (!ragQuery.trim()) return;
    ragQueryMutation.mutate({ query: ragQuery.trim(), topK: 5 });
  }

  function handleMemorySubmit(e: FormEvent) {
    e.preventDefault();
    if (!memContent.trim() || !memConsent) return;
    createMemMutation.mutate({
      category: memCategory,
      content: memContent.trim(),
      consentGranted: memConsent,
    });
  }

  function handleFileChange(e: ChangeEvent<HTMLInputElement>) {
    const file = e.target.files?.[0];
    if (!file) return;
    setImageName(file.name);
    setImageMime(file.type || "image/png");
    const reader = new FileReader();
    reader.onload = () => {
      const result = typeof reader.result === "string" ? reader.result : "";
      const commaIdx = result.indexOf(",");
      setImageBase64(commaIdx >= 0 ? result.slice(commaIdx + 1) : result);
    };
    reader.readAsDataURL(file);
  }

  function handleVisionSubmit(e: FormEvent) {
    e.preventDefault();
    if (!imageBase64) return;
    visionMutation.mutate({
      mode: visionMode,
      prompt: visionPrompt.trim() || undefined,
      imageBase64,
      mimeType: imageMime,
    });
  }

  return (
    <div className="space-y-6">
      <div>
        <h1 className="text-2xl font-bold tracking-tight">
          Knowledge Base, Memory &amp; Vision
        </h1>
        <p className="mt-1 text-sm text-muted-foreground">
          Tenant-isolated RAG retrieval with source citations, consent-first
          long-term memory, and on-demand Vision/OCR analysis.
        </p>
      </div>

      <Tabs value={activeTab} onValueChange={setActiveTab} className="space-y-4">
        <TabsList>
          <TabsTrigger value="rag" className="gap-2">
            <BookOpen className="h-4 w-4" />
            Knowledge &amp; RAG
          </TabsTrigger>
          <TabsTrigger value="memory" className="gap-2">
            <Brain className="h-4 w-4" />
            Consented Memory
          </TabsTrigger>
          <TabsTrigger value="vision" className="gap-2">
            <Eye className="h-4 w-4" />
            Vision &amp; OCR
          </TabsTrigger>
        </TabsList>

        <TabsContent value="rag" className="space-y-6">
          <div className="grid gap-6 lg:grid-cols-2">
            <Card>
              <CardHeader>
                <CardTitle className="text-base">
                  Add Knowledge Document
                </CardTitle>
                <CardDescription>
                  Indexed strictly within your tenant namespace for grounded Q&amp;A.
                </CardDescription>
              </CardHeader>
              <CardContent>
                <form onSubmit={handleDocSubmit} className="space-y-3">
                  <Input
                    placeholder="Document title (e.g., ESP32-S3 Pinout Notes)"
                    value={docTitle}
                    onChange={(e) => setDocTitle(e.target.value)}
                    required
                  />
                  <textarea
                    rows={5}
                    className="w-full rounded-lg border border-input bg-background px-3 py-2 text-sm focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
                    placeholder="Paste study notes, lecture summaries, or technical docs..."
                    value={docContent}
                    onChange={(e) => setDocContent(e.target.value)}
                    required
                  />
                  {createDocMutation.error && (
                    <ProblemAlert error={createDocMutation.error} />
                  )}
                  <Button
                    type="submit"
                    disabled={createDocMutation.isPending}
                    className="w-full"
                  >
                    <FileText className="h-4 w-4" />
                    {createDocMutation.isPending
                      ? "Indexing..."
                      : "Save & Index Document"}
                  </Button>
                </form>
              </CardContent>
            </Card>

            <Card>
              <CardHeader>
                <CardTitle className="text-base">Ask Your Knowledge Base</CardTitle>
                <CardDescription>
                  Answers are grounded in your indexed documents with citations.
                </CardDescription>
              </CardHeader>
              <CardContent className="space-y-4">
                <form onSubmit={handleRagSubmit} className="flex gap-2">
                  <Input
                    placeholder="Ask a question about your uploaded notes..."
                    value={ragQuery}
                    onChange={(e) => setRagQuery(e.target.value)}
                    required
                  />
                  <Button type="submit" disabled={ragQueryMutation.isPending}>
                    <Search className="h-4 w-4" />
                    Ask
                  </Button>
                </form>
                {ragQueryMutation.error && (
                  <ProblemAlert error={ragQueryMutation.error} />
                )}
                {ragResult && (
                  <div
                    className="space-y-3 rounded-lg border border-border bg-muted/40 p-4"
                    data-testid="rag-answer-panel"
                  >
                    <div className="flex flex-wrap items-center gap-2">
                      <Badge
                        variant={ragResult.grounded ? "success" : "secondary"}
                      >
                        {ragResult.grounded ? "Grounded" : "Not Grounded"}
                      </Badge>
                      <Badge variant="outline">
                        {ragResult.provider} / {ragResult.model}
                      </Badge>
                    </div>
                    <p className="text-sm whitespace-pre-wrap">
                      {ragResult.answer}
                    </p>
                    {ragResult.citations.length > 0 && (
                      <div className="space-y-2 border-t border-border pt-2">
                        <p className="text-xs font-semibold uppercase tracking-wide text-muted-foreground">
                          Citations ({ragResult.citations.length})
                        </p>
                        {ragResult.citations.map((c, idx) => (
                          <div
                            key={`${c.chunkId}-${idx}`}
                            className="rounded-md bg-background p-2.5 text-xs"
                          >
                            <div className="flex items-center justify-between font-medium">
                              <span>
                                [{idx + 1}] {c.title} (chunk #{c.chunkIndex})
                              </span>
                              <span className="text-muted-foreground">
                                score {c.score.toFixed(2)}
                              </span>
                            </div>
                            <p className="mt-1 text-muted-foreground">
                              {c.excerpt}
                            </p>
                          </div>
                        ))}
                      </div>
                    )}
                  </div>
                )}
              </CardContent>
            </Card>
          </div>

          <Card>
            <CardHeader>
              <CardTitle className="text-base">Indexed Documents</CardTitle>
            </CardHeader>
            <CardContent>
              {docsQuery.error && <ProblemAlert error={docsQuery.error} />}
              {docsQuery.data?.items.length ? (
                <div className="divide-y divide-border">
                  {docsQuery.data.items.map((doc) => (
                    <div
                      key={doc.id}
                      className="flex items-center justify-between py-3"
                    >
                      <div>
                        <p className="text-sm font-medium">{doc.title}</p>
                        <p className="text-xs text-muted-foreground">
                          {doc.chunkCount} chunks · {doc.contentSizeBytes} bytes ·{" "}
                          {doc.status}
                        </p>
                      </div>
                      <Button
                        variant="ghost"
                        size="sm"
                        aria-label={`Delete ${doc.title}`}
                        onClick={() => deleteDocMutation.mutate(doc.id)}
                      >
                        <Trash2 className="h-4 w-4 text-destructive" />
                      </Button>
                    </div>
                  ))}
                </div>
              ) : (
                <p className="text-sm text-muted-foreground">
                  No documents indexed yet.
                </p>
              )}
            </CardContent>
          </Card>
        </TabsContent>

        <TabsContent value="memory" className="space-y-6">
          <Card>
            <CardHeader>
              <CardTitle className="flex items-center gap-2 text-base">
                <ShieldCheck className="h-4 w-4 text-primary" />
                Save Consented Memory
              </CardTitle>
              <CardDescription>
                NOVA only stores personal study preferences when explicit consent
                is granted. You can delete any item at any time.
              </CardDescription>
            </CardHeader>
            <CardContent>
              <form onSubmit={handleMemorySubmit} className="space-y-3">
                <div className="flex flex-col gap-3 sm:flex-row">
                  <select
                    aria-label="Memory category"
                    value={memCategory}
                    onChange={(e) => setMemCategory(e.target.value)}
                    className="h-10 rounded-lg border border-input bg-background px-3 text-sm"
                  >
                    <option value="STUDY_GOAL">Study Goal</option>
                    <option value="PREFERENCE">Preference</option>
                    <option value="PROJECT_CONTEXT">Project Context</option>
                  </select>
                  <Input
                    placeholder="e.g., Prefer concise Vietnamese explanations with code examples"
                    value={memContent}
                    onChange={(e) => setMemContent(e.target.value)}
                    required
                  />
                </div>
                <label className="flex items-center gap-2 text-sm">
                  <input
                    type="checkbox"
                    checked={memConsent}
                    onChange={(e) => setMemConsent(e.target.checked)}
                  />
                  <span>
                    I explicitly consent to NOVA storing this memory item for my
                    account.
                  </span>
                </label>
                {createMemMutation.error && (
                  <ProblemAlert error={createMemMutation.error} />
                )}
                <Button
                  type="submit"
                  disabled={!memConsent || createMemMutation.isPending}
                >
                  Save Memory
                </Button>
              </form>
            </CardContent>
          </Card>

          <Card>
            <CardHeader>
              <CardTitle className="text-base">Stored Memories</CardTitle>
            </CardHeader>
            <CardContent>
              {memoryQuery.data?.items.length ? (
                <div className="divide-y divide-border">
                  {memoryQuery.data.items.map((item) => (
                    <div
                      key={item.id}
                      className="flex items-center justify-between gap-4 py-3"
                    >
                      <div>
                        <div className="flex items-center gap-2">
                          <Badge variant="outline">{item.category}</Badge>
                          <Badge variant="success">Consented</Badge>
                        </div>
                        <p className="mt-1 text-sm">{item.content}</p>
                      </div>
                      <Button
                        variant="ghost"
                        size="sm"
                        aria-label={`Delete memory ${item.id}`}
                        onClick={() => deleteMemMutation.mutate(item.id)}
                      >
                        <Trash2 className="h-4 w-4 text-destructive" />
                      </Button>
                    </div>
                  ))}
                </div>
              ) : (
                <p className="text-sm text-muted-foreground">
                  No memories stored yet.
                </p>
              )}
            </CardContent>
          </Card>
        </TabsContent>

        <TabsContent value="vision" className="space-y-6">
          <Card>
            <CardHeader>
              <CardTitle className="text-base">
                On-Demand Vision &amp; OCR
              </CardTitle>
              <CardDescription>
                Upload a single PNG, JPEG, or WEBP image (max 4 MB). Raw images
                are not permanently stored in PostgreSQL.
              </CardDescription>
            </CardHeader>
            <CardContent>
              <form onSubmit={handleVisionSubmit} className="space-y-3">
                <div className="flex flex-wrap items-center gap-3">
                  <select
                    aria-label="Vision mode"
                    value={visionMode}
                    onChange={(e) =>
                      setVisionMode(e.target.value as VisionMode)
                    }
                    className="h-10 rounded-lg border border-input bg-background px-3 text-sm"
                  >
                    <option value="OCR">OCR (Extract Text)</option>
                    <option value="STUDY_ASSIST">Study Assist</option>
                    <option value="DESCRIBE">Describe Image</option>
                  </select>
                  <label className="inline-flex cursor-pointer items-center gap-2 rounded-lg border border-input px-3 py-2 text-sm hover:bg-muted">
                    <Upload className="h-4 w-4" />
                    <span>{imageName || "Choose Image"}</span>
                    <input
                      type="file"
                      accept="image/png,image/jpeg,image/webp"
                      onChange={handleFileChange}
                      className="hidden"
                    />
                  </label>
                </div>
                <Input
                  placeholder="Optional prompt (e.g., Summarize the formula on the board)"
                  value={visionPrompt}
                  onChange={(e) => setVisionPrompt(e.target.value)}
                />
                {visionMutation.error && (
                  <ProblemAlert error={visionMutation.error} />
                )}
                <Button
                  type="submit"
                  disabled={!imageBase64 || visionMutation.isPending}
                >
                  {visionMutation.isPending ? "Analyzing..." : "Analyze Image"}
                </Button>
              </form>

              {visionResult && (
                <div className="mt-4 space-y-2 rounded-lg border border-border bg-muted/40 p-4">
                  <div className="flex items-center gap-2">
                    <Badge>{visionResult.mode}</Badge>
                    <Badge variant="outline">{visionResult.provider}</Badge>
                  </div>
                  <p className="text-sm font-medium">{visionResult.summary}</p>
                  {visionResult.extractedText && (
                    <pre className="overflow-x-auto rounded bg-background p-2 text-xs whitespace-pre-wrap">
                      {visionResult.extractedText}
                    </pre>
                  )}
                </div>
              )}
            </CardContent>
          </Card>

          <Card>
            <CardHeader>
              <CardTitle className="text-base">Recent Vision Analyses</CardTitle>
            </CardHeader>
            <CardContent>
              {visionHistoryQuery.data?.items.length ? (
                <div className="space-y-3">
                  {visionHistoryQuery.data.items.map((item) => (
                    <div
                      key={item.id}
                      className="rounded-lg border border-border p-3 text-sm"
                    >
                      <div className="flex items-center justify-between">
                        <Badge variant="outline">{item.mode}</Badge>
                        <span className="text-xs text-muted-foreground">
                          {item.provider}
                        </span>
                      </div>
                      <p className="mt-1">{item.summary}</p>
                    </div>
                  ))}
                </div>
              ) : (
                <p className="text-sm text-muted-foreground">
                  No vision analyses yet.
                </p>
              )}
            </CardContent>
          </Card>
        </TabsContent>
      </Tabs>
    </div>
  );
}
