import Service from '../../utils/request';
import type { AiChatRequest, AiChatResponse, AiFeedbackRequest } from './interfaces';

class AiService extends Service {
  chat(data: AiChatRequest) {
    return this.post<AiChatResponse>({ url: '/api/ai/chat', data });
  }

  feedback(data: AiFeedbackRequest) {
    return this.post<void>({ url: '/api/ai/feedback', data });
  }
}

export const aiService = new AiService();
