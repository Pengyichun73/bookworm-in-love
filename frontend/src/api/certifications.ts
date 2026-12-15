import Service from '../utils/request';
export interface Certification {
  id: number; revision: number; type: 'singer' | 'official'; name: string;
  evidenceUrl: string; statement: string; status: 'pending' | 'approved' | 'rejected' | 'revoked'; reason: string; updatedAt: string;
}
export interface CertificationApplication {
  revision: number; type: 'singer' | 'official'; name: string; evidenceUrl: string; statement: string; confirmed: boolean;
}
class CertificationsApi extends Service {
  own() { return this.get<Certification | null>({ url: '/api/user/certifications/me', loading: false }); }
  apply(data: CertificationApplication) { return this.post<Certification>({ url: '/api/user/certifications/me', data, loading: false }); }
  list(after = 0) { return this.get<Certification[]>({ url: '/api/user/certifications/review', data: { after }, loading: false }); }
  review(id: number, revision: number, decision: string, reason: string) {
    return this.post<Certification>({ url: `/api/user/certifications/review/${id}`, data: { revision, decision, reason }, loading: false });
  }
  badge(id: number, signal?: AbortSignal) {
    return this.get<{ label?: string; name?: string; type?: string }>({ url: `/api/user/certifications/public/${id}`, signal, loading: false });
  }
}
export const certificationsApi = new CertificationsApi();
