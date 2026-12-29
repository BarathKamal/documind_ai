/* Verifies document selection, authenticated question flow and answer citations. */
import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import Chat from '../pages/Chat.jsx';

const { askQuestion, listDocuments } = vi.hoisted(() => ({
  askQuestion: vi.fn(),
  listDocuments: vi.fn(),
}));

vi.mock('../services/chatService.js', () => ({ askQuestion }));
vi.mock('../services/documentService.js', () => ({ listDocuments }));

function renderChat() {
  /* Mount the chat page with routing context, as it is mounted by the app. */
  return render(<MemoryRouter><Chat /></MemoryRouter>);
}

describe('Chat page', () => {
  beforeEach(() => {
    listDocuments.mockReset();
    askQuestion.mockReset();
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
  });
});
