export interface GuestTurn {
  questionId: string;
  question: string;
  answer: string;
  status: 'completed';
  trackId?: number;
  albumId?: number;
  creatorId?: number;
}

export interface AiChatRequest {
  requestId?: string;
  retryTraceId?: string;
  sourceVersion?: string;
  confirmedRevisionId?: number;
  guestContextConsent?: boolean;
  guestTurns?: GuestTurn[];
  creatorId?: number;
  sessionId: string;
  question: string;
  albumId?: number;
  trackId?: number;
  rankingCategoryId?: number;
  rankingDimension?: string;
  analysisMode?: 'summary' | 'highlights' | 'question';
  spoilerUntilMs?: number;
  pagePath?: string;
  pageTitle?: string;
  playbackPositionMs?: number;
}

export interface CatalogEvidence { albumId: number | null; title: string; path: string; text: string; source: string }

export interface RankingEntry {
  rank: number; albumId: number; title: string; creator: string | null; trackCount: number | null;
  value: number | null; path: string;
}
export interface RankingSnapshot {
  categoryId: number; categoryName: string; dimension: string; dimensionLabel: string;
  retrievedAt: string; defaultCategory: boolean; fetchedCount: number; entries: RankingEntry[];
}

export interface AiCitation {
  chunkId: number | null;
  documentId: number | null;
  title: string | null;
  snippet: string | null;
  score: number | null;
  trackId?: number;
  startMs?: number;
  endMs?: number;
  revisionId?: number;
  sourceKind?: string;
  sourceId?: number;
}

export interface MediaPatch {
  kind: 'album' | 'track';
  id: number;
  coverUrl: string | null;
  coverStatus: 'ready' | 'fallback';
}

export interface MediaCard extends Omit<MediaPatch, 'coverStatus'> {
  title: string;
  creator: string | null;
  meta: string | null;
  path: string;
  coverStatus: MediaPatch['coverStatus'] | 'loading';
}

export interface AiChatResponse {
  requestId?: string;
  questionId?: string;
  currentRevisionId?: number;
  mediaCards?: MediaCard[];
  sessionId?: string;
  answer: string;
  citations: AiCitation[];
  retrievalMode: 'vector' | 'keyword' | string;
  hydeUsed: boolean;
  toolsUsed: string[];
  latencyMs: number;
  traceId: string;
  businessEvidence?: CatalogEvidence[];
  answerMode?: 'business' | 'knowledge';
  queryStatus?: 'ok' | 'empty' | 'unavailable' | 'clarification' | 'refused' | 'generation_failed';
  ranking?: RankingSnapshot | null;
}

export type AttemptStatus = 'generating' | 'completed' | 'failed' | 'cancelled' | 'unknown';
export interface AiVersion {
  status: AttemptStatus;
  localOnly?: boolean;
  requestId?: string;
  questionId?: string;
  traceId?: string;
  question?: string;
  content?: string | null;
  snapshot?: Omit<AiChatRequest, 'sessionId'> | null;
  data?: Omit<AiChatResponse, 'answer'> | null;
  adopted?: boolean | 0 | 1;
  helpful?: boolean | 0 | 1 | null;
  acceptedAt?: string;
  queryStatus?: AiChatResponse['queryStatus'];
}
export interface AiQuestion { questionId: string; question: string; versions: AiVersion[] }

export interface AiSessionSummary { parentSessionId?: string; parentTraceId?: string; sessionId: string; title: string; messageCount: number; lastStatus: string; updatedAt: string }
export interface AiHistoryMessage { id: number; traceId: string; role: 'user' | 'assistant'; content: string; status: 'completed' | 'cancelled' | 'failed'; queryStatus?: string; retrievalMode?: string; createdAt: string; data?: Omit<AiChatResponse, 'answer'> | null }

export interface AiFeedbackRequest {
  traceId: string;
  sessionId: string;
  question?: string;
  answerDigest?: string;
  helpful: boolean;
  reason?: string;
}
