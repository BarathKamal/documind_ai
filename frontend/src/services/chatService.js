/* Sends authenticated user questions to the Spring Boot chat endpoint. */
import api from './api.js';

// Submit a question with its optional document and existing conversation scope.
export async function askQuestion({ question, documentId, conversationId }) {
  const payload = { question };
  if (documentId !== undefined && documentId !== null) payload.documentId = documentId;
  if (conversationId !== undefined && conversationId !== null) payload.conversationId = conversationId;
  const { data } = await api.post('/api/chat', payload);
  return data;
}

// Load one page of owned conversations or messages in a selected conversation.
export async function getConversationHistory({ conversationId, page = 0, size = 20, signal } = {}) {
  const params = { page, size };
  if (conversationId !== undefined && conversationId !== null) params.conversationId = conversationId;
  const { data } = await api.get('/api/chat/history', { params, signal });
  return data;
}
