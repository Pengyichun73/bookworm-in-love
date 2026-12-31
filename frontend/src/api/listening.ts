import Service, { type RequestSession } from '../utils/request';

export interface ListeningEvent {
  study?: import('./study').Context;
  sessionId: string; sequence: number; type: 'start' | 'sample' | 'pause' | 'seek' | 'buffering' | 'end';
  trackId: number; albumId: number; elapsedMs: number; positionStartMs: number; positionEndMs: number;
  playbackRate: number; clientEndedAt: number;
}
export interface ListeningStatistics {
  enabled: boolean; metricVersion: number; timezone: string; firstObservedAt?: string | null; scope?: string;
  days: { date: string; eligibleWallMs: number | null; status: 'unknown' | 'reported' | 'incomplete' | 'pending'; computedAt: string | null }[];
}
class ListeningService extends Service {
  events(events: ListeningEvent[], session: RequestSession, signal: AbortSignal, keepalive = false) {
    return this.post<{ accepted: unknown[]; duplicates: unknown[]; rejected: unknown[] }>({ url: '/api/user/listening/events', data: { events }, session, signal, keepalive });
  }
  statistics(from: string, to: string, options: { session?: RequestSession; signal?: AbortSignal } = {}) {
    return this.get<ListeningStatistics>({ url: '/api/user/listening/statistics', data: { from, to }, ...options });
  }
}
export const listeningService = new ListeningService();
