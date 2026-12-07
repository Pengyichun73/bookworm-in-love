export interface AiChatRequest {
  creatorId?: number;
  sessionId: string;
  question: string;
  albumId?: number;
  trackId?: number;
  rankingCategoryId?: number;
  rankingDimension?: string;
  analysisMode?: 'summary' | 'highlights' | 'question';
  spoilerUntilMs?: number;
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

export interface AiChatResponse {
  answer: string;
  citations: AiCitation[];
  retrievalMode: 'vector' | 'keyword' | string;
  hydeUsed: boolean;
  toolsUsed: string[];
  latencyMs: number;
  traceId: string;
  businessEvidence?: CatalogEvidence[];
  answerMode?: 'business' | 'knowledge';
  queryStatus?: 'ok' | 'empty' | 'unavailable' | 'clarification';
  ranking?: RankingSnapshot | null;
}

export interface AiFeedbackRequest {
  traceId: string;
  question: string;
  answerDigest: string;
  helpful: boolean;
  reason?: string;
}
