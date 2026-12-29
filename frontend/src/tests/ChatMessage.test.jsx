/* Verifies accessible rendering for grounded, blocked and unsupported chat answers. */
import { render, screen } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import ChatMessage from '../components/ChatMessage.jsx';

describe('ChatMessage', () => {
  it('shows grounded status, citation page, and score when provided', () => {
    /* Render source metadata without changing the saved citation values. */
    render(<ChatMessage message={{ role: 'ASSISTANT', answer: 'Twenty-four days.', grounded: true, blocked: false,
      sources: [{ document: 'policy.pdf', page: 1, chunkId: 'chunk-1', score: 0.92 }] }} />);

    expect(screen.getByText('Grounded in your documents')).toBeInTheDocument();
    expect(screen.getByText('policy.pdf, page 1')).toBeInTheDocument();
    expect(screen.getByText('92% match')).toBeInTheDocument();
  });

  it('renders a source without a page or score when those values are absent', () => {
    /* Do not invent source page or score metadata that the server did not return. */
    render(<ChatMessage message={{ role: 'ASSISTANT', content: 'Answer.', grounded: true, blocked: false,
      sources: [{ document: 'notes.txt', page: null, chunkId: 'chunk-2', score: null }] }} />);

    expect(screen.getByText('notes.txt')).toBeInTheDocument();
    expect(screen.queryByText(/page/)).not.toBeInTheDocument();
    expect(screen.queryByText(/match/)).not.toBeInTheDocument();
  });

  it('distinguishes blocked and not-found outcomes for assistive technology', () => {
    /* Expose explicit outcome labels while keeping the answer text readable. */
    const { rerender } = render(<ChatMessage message={{ role: 'ASSISTANT', content: 'No matching evidence.',
      grounded: false, blocked: false, sources: [] }} />);
    expect(screen.getByText('Not found in your documents')).toBeInTheDocument();
    rerender(<ChatMessage message={{ role: 'ASSISTANT', content: 'Request refused.', grounded: false,
      blocked: true, sources: [] }} />);
    expect(screen.getByText('Request blocked')).toBeInTheDocument();
  });
});
