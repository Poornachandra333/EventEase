import axiosInstance from './axios';

export interface ChatMessage {
  role: 'user' | 'assistant' | 'system';
  content: string;
}

export interface ChatRequest {
  messages: ChatMessage[];
}

export interface ChatResponse {
  response: string;
  sources: Array<{
    sourceId: string;
    title: string;
    documentType: string;
  }>;
}

export const sendChatMessage = async (messages: ChatMessage[]): Promise<ChatResponse> => {
  const response = await axiosInstance.post<ChatResponse>('/ai/chat', { messages });
  return response.data;
};
