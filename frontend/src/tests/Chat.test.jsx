/* Verifies document selection, authenticated question flow and answer citations. */
import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import Chat from '../pages/Chat.jsx';

const { askQuestion, getConversationHistory, listDocuments } = vi.hoisted(() => ({
  askQuestion: vi.fn(),
  getConversationHistory: vi.fn(),
  listDocuments: vi.fn(),
}));

vi.mock('../services/chatService.js', () => ({ askQuestion, getConversationHistory }));
vi.mock('../services/documentService.js', () => ({ listDocuments }));

function renderChat() {
  /* Mount the chat page with routing context, as it is mounted by the app. */
  return render(<MemoryRouter><Chat /></MemoryRouter>);
}

describe('Chat page', () => {
  beforeEach(() => {
    listDocuments.mockReset();
    askQuestion.mockReset();
    getConversationHistory.mockReset();
    getConversationHistory.mockResolvedValue({ items: [], page: 0, size: 20, totalElements: 0, totalPages: 0 });
    listDocuments.mockResolvedValue({ items: [
      { id: 12, filename: 'policy.pdf', status: 'READY', deletionPending: false },
      { id: 13, filename: 'processing.pdf', status: 'PROCESSING', deletionPending: false },
      { id: 14, filename: 'pending-delete.pdf', status: 'READY', deletionPending: true },
    ], totalPages: 1 });
  });

  it('offers all documents or only ready, non-deleting individual documents', async () => {
    /* Keep ineligible document states out of the selection list. */
    renderChat();
    expect(await screen.findByRole('option', { name: 'policy.pdf' })).toBeInTheDocument();
    expect(screen.getByRole('option', { name: 'All ready documents' })).toBeInTheDocument();
    expect(screen.queryByRole('option', { name: 'processing.pdf' })).not.toBeInTheDocument();
    expect(screen.queryByRole('option', { name: 'pending-delete.pdf' })).not.toBeInTheDocument();
  });

  it('submits selected document scope and renders grounded citations', async () => {
    /* Send the selected document ID and render only source details returned by Spring Boot. */
    const user = userEvent.setup();
    askQuestion.mockResolvedValue({ conversationId: 51, messageId: 88, answer: 'The policy grants 24 days.',
      sources: [{ documentId: 12, document: 'policy.pdf', page: 1, chunkId: 'u7-d12-c0001', score: 0.92 }],
      grounded: true, blocked: false, reason: null });
    renderChat();
    await user.selectOptions(await screen.findByLabelText('Search in'), '12');
    await user.type(screen.getByLabelText('Ask a question'), 'How much leave?');
    await user.click(screen.getByRole('button', { name: 'Ask question' }));

    expect(await screen.findByText('The policy grants 24 days.')).toBeInTheDocument();
    expect(screen.getByText('Grounded in your documents')).toBeInTheDocument();
    expect(screen.getByText('policy.pdf, page 1')).toBeInTheDocument();
    expect(askQuestion).toHaveBeenCalledWith({ question: 'How much leave?', documentId: 12, conversationId: undefined });
  });

  it('sends the next question in the conversation returned by the backend', async () => {
    /* Reuse the server-created conversation ID for subsequent submissions. */
    const user = userEvent.setup();
    askQuestion.mockResolvedValue({ conversationId: 51, answer: 'First answer.', sources: [], grounded: false,
      blocked: false, reason: 'no_relevant_context' });
    renderChat();
    await user.type(await screen.findByLabelText('Ask a question'), 'First question');
    await user.click(screen.getByRole('button', { name: 'Ask question' }));
    await screen.findByText('First answer.');
    await user.type(screen.getByLabelText('Ask a question'), 'Second question');
    await user.click(screen.getByRole('button', { name: 'Ask question' }));

    await waitFor(() => expect(askQuestion).toHaveBeenLastCalledWith({
      question: 'Second question', documentId: undefined, conversationId: 51,
    }));
  });

  it('renders blocked and not-found outcomes from the backend', async () => {
    /* Present safe backend fallbacks with their corresponding outcome states. */
    const user = userEvent.setup();
    askQuestion.mockResolvedValueOnce({ conversationId: 51, answer: 'I could not find this in your documents.',
      sources: [], grounded: false, blocked: false, reason: 'no_relevant_context' })
      .mockResolvedValueOnce({ conversationId: 51, answer: 'I cannot help with that request.',
        sources: [], grounded: false, blocked: true, reason: 'prompt_injection' });
    renderChat();
    await user.type(await screen.findByLabelText('Ask a question'), 'Unrelated question');
    await user.click(screen.getByRole('button', { name: 'Ask question' }));
    expect(await screen.findByText('Not found in your documents')).toBeInTheDocument();
    await user.type(screen.getByLabelText('Ask a question'), 'Unsafe question');
    await user.click(screen.getByRole('button', { name: 'Ask question' }));
    expect(await screen.findByText('Request blocked')).toBeInTheDocument();
  });

  it('shows safe request errors and prevents an empty submission', async () => {
    /* Surface the backend's safe message and do not send a blank question. */
    const user = userEvent.setup();
    renderChat();
    const submit = screen.getByRole('button', { name: 'Ask question' });
    expect(submit).toBeDisabled();
    askQuestion.mockRejectedValue({ response: { data: { code: 'RAG_UNAVAILABLE', message: 'Answer service unavailable.' } } });
    await user.type(await screen.findByLabelText('Ask a question'), 'Question?');
    await user.click(screen.getByRole('button', { name: 'Ask question' }));

    expect(await screen.findByRole('alert')).toHaveTextContent('Answer service unavailable.');
    expect(screen.getByLabelText('Ask a question')).toHaveValue('Question?');
    expect(screen.queryByText('Question?', { selector: '.chat-message--user p' })).not.toBeInTheDocument();
  });

  it('keeps the question available for retry after a failed request', async () => {
    /* Preserve the user's draft and avoid adding a failed request as a completed message. */
    const user = userEvent.setup();
    askQuestion.mockRejectedValueOnce({ response: { data: { code: 'RAG_UNAVAILABLE', message: 'Try again.' } } })
      .mockResolvedValueOnce({ conversationId: 72, answer: 'Found it.', sources: [], grounded: true, blocked: false });
    renderChat();
    const input = await screen.findByLabelText('Ask a question');
    await user.type(input, 'Question to retry');
    await user.click(screen.getByRole('button', { name: 'Ask question' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('Try again.');
    expect(input).toHaveValue('Question to retry');
    await user.click(screen.getByRole('button', { name: 'Ask question' }));
    expect(await screen.findByText('Found it.')).toBeInTheDocument();
    expect(askQuestion).toHaveBeenCalledTimes(2);
  });

  it('loads a saved conversation and restores its messages and citations', async () => {
    /* Restore persisted messages from the history endpoint when a conversation is selected. */
    const user = userEvent.setup();
    getConversationHistory.mockImplementation(async ({ conversationId } = {}) => conversationId
      ? { conversation: { id: 70, title: 'Leave policy' }, items: [
        { id: 1, role: 'USER', content: 'How much leave?' },
        { id: 2, role: 'ASSISTANT', content: '24 days.', grounded: true, blocked: false,
          sources: [{ documentId: 12, document: 'policy.pdf', page: 1, chunkId: 'u7-d12-c0001', score: 0.9 }] },
      ], page: 0, size: 20, totalElements: 2, totalPages: 1 }
      : { items: [{ id: 70, title: 'Leave policy', updatedAt: '2026-01-01T00:00:00Z' }], page: 0, size: 20,
        totalElements: 1, totalPages: 1 });
    renderChat();
    await user.click(await screen.findByRole('button', { name: /Leave policy/ }));

    expect(await screen.findByText('How much leave?')).toBeInTheDocument();
    expect(screen.getByText('24 days.')).toBeInTheDocument();
    expect(screen.getByText('policy.pdf, page 1')).toBeInTheDocument();
    expect(getConversationHistory).toHaveBeenCalledWith({ conversationId: 70, page: 0, size: 20, signal: expect.any(AbortSignal) });
  });

  it('paginates saved messages and starts a new exchange without deleting history', async () => {
    /* Expose older messages through the server page controls and keep history available. */
    const user = userEvent.setup();
    getConversationHistory.mockImplementation(async ({ conversationId, page = 0 } = {}) => {
      if (!conversationId) return { items: [{ id: 70, title: 'Leave policy' }], totalPages: 1 };
      return { items: [{ id: page + 1, role: 'USER', content: page === 0 ? 'Oldest page item' : 'Newer page item' }],
        page, size: 20, totalElements: 21, totalPages: 2 };
    });
    renderChat();
    await user.click(await screen.findByRole('button', { name: /Leave policy/ }));
    expect(await screen.findByText('Oldest page item')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Older messages' })).toBeDisabled();
    await user.click(screen.getByRole('button', { name: 'Newer messages' }));
    expect(await screen.findByText('Newer page item')).toBeInTheDocument();
    expect(screen.getByText('Page 2 of 2')).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'New chat' }));
    expect(screen.getByText('Ask your first question')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /Leave policy/ })).toBeInTheDocument();
  });

  it('shows empty and failed conversation history states with retry', async () => {
    /* Render history loading failures safely and allow users to retry the list request. */
    const user = userEvent.setup();
    getConversationHistory.mockRejectedValueOnce({ response: { data: { code: 'UNAVAILABLE', message: 'History unavailable.' } } })
      .mockResolvedValueOnce({ items: [], page: 0, size: 20, totalElements: 0, totalPages: 0 });
    renderChat();
    expect(await screen.findByRole('alert')).toHaveTextContent('History unavailable.');
    await user.click(screen.getByRole('button', { name: 'Retry' }));
    expect(await screen.findByText('No saved conversations yet.')).toBeInTheDocument();
  });
});
