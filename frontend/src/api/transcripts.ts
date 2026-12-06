import Service from '../utils/request';

export interface TranscriptCue { startMs: number; endMs: number; text: string }
export interface Transcript { available?: boolean; revisionId?: number; sourceName?: string; cues: TranscriptCue[]; trackId?: number; id?: number }
export interface TranscriptRevision {
  id: number; track_id: number; format: string; source_name: string;
  status: 'pending' | 'approved' | 'rejected' | 'superseded' | 'withdrawn';
  review_reason: string | null; create_time: string;
}

class TranscriptService extends Service {
  published(trackId: number, signal?: AbortSignal) { return this.get<Transcript>({ url: `/api/album/transcripts/tracks/${trackId}`, signal }); }
  submissions(trackId: number) { return this.get<{ canReview: boolean; records: TranscriptRevision[] }>({ url: `/api/album/transcripts/tracks/${trackId}/submissions` }); }
  preview(id: number, signal?: AbortSignal) { return this.get<Transcript>({ url: `/api/album/transcripts/revisions/${id}`, signal }); }
  submit(trackId: number, file: File, sourceName: string, rightsConfirmed: boolean, signal?: AbortSignal) {
    const data = new FormData();
    data.append('file', file);
    data.append('sourceName', sourceName);
    data.append('rightsConfirmed', String(rightsConfirmed));
    return this.post<number>({ url: `/api/album/transcripts/tracks/${trackId}`, data, signal });
  }
  review(id: number, decision: string, reason: string) {
    return this.post({ url: `/api/album/transcripts/revisions/${id}/review`, data: { decision, reason } });
  }
}

export const transcriptsService = new TranscriptService();
