export interface AiChatRequest {
  sessionId: string;
  question: string;
  albumId?: number;
}

export interface AiCitation {
  chunkId: number | null;
  documentId: number | null;
  title: string | null;
  snippet: string | null;
  score: number | null;
}

export interface AiChatResponse {
  answer: string;
  citations: AiCitation[];
  retrievalMode: 'vector' | 'keyword' | string;
  hydeUsed: boolean;
  toolsUsed: string[];
  latencyMs: number;
  traceId: string;
}

export interface AiFeedbackRequest {
  traceId: string;
  question: string;
  answerDigest: string;
  helpful: boolean;
  reason?: string;
}
