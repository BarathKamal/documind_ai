/* Provides document-scoped question submission and evidence-citation display. */
import { useEffect, useRef, useState } from 'react';
import { askQuestion } from '../services/chatService.js';
import { listDocuments } from '../services/documentService.js';
import { describeApiError } from '../utils/apiError.js';

const DOCUMENT_PAGE_SIZE = 100;

// Load every page so the selector includes all ready documents owned by the user.
async function loadOwnedDocuments(signal) {
  const first = await listDocuments(0, DOCUMENT_PAGE_SIZE, signal);
  const pages = [first];
  for (let page = 1; page < first.totalPages; page += 1) {
    pages.push(await listDocuments(page, DOCUMENT_PAGE_SIZE, signal));
  }
  return pages.flatMap((result) => result.items);
}

// Format a citation location without inventing a page when the API has none.
function citationLocation(source) {
  return source.page ? source.document + ', page ' + source.page : source.document;
}

// Render the first question and answer experience without mixing history navigation into this task.
export default function Chat() {
  const [documents, setDocuments] = useState([]);
  const [documentsLoading, setDocumentsLoading] = useState(true);
  const [documentsError, setDocumentsError] = useState('');
  const [documentId, setDocumentId] = useState('');
  const [question, setQuestion] = useState('');
  const [messages, setMessages] = useState([]);
  const [conversationId, setConversationId] = useState(null);
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState('');
  const messageListRef = useRef(null);

  useEffect(() => {
    const controller = new AbortController();
    // Request all owned documents and expose only query-eligible entries.
    async function loadDocuments() {
      setDocumentsLoading(true);
      try {
        const owned = await loadOwnedDocuments(controller.signal);
        if (controller.signal.aborted) return;
        setDocuments(owned.filter((item) => item.status === 'READY' && !item.deletionPending));
        setDocumentsError('');
      } catch (failure) {
        if (!controller.signal.aborted) {
          setDocumentsError(describeApiError(failure, 'Unable to load available documents.').message);
        }
      } finally {
        if (!controller.signal.aborted) setDocumentsLoading(false);
      }
    }
    loadDocuments();
    return () => controller.abort();
  }, []);

  useEffect(() => {
    // Keep the latest exchange visible after each question or answer arrives.
    messageListRef.current?.scrollTo?.({ top: messageListRef.current.scrollHeight, behavior: 'smooth' });
  }, [messages, submitting]);

  // Validate and submit a question, then retain its response in the active exchange.
  async function submitQuestion(event) {
    event.preventDefault();
    const value = question.trim();
    if (!value || value.length > 1000 || submitting) return;
    setError('');
    setSubmitting(true);
    setMessages((current) => [...current, { role: 'USER', content: value }]);
    setQuestion('');
    try {
      const result = await askQuestion({
        question: value,
        documentId: documentId ? Number(documentId) : undefined,
        conversationId: conversationId ?? undefined,
      });
      setConversationId(result.conversationId);
      setMessages((current) => [...current, { role: 'ASSISTANT', ...result }]);
    } catch (failure) {
      setError(describeApiError(failure, 'Your question could not be answered. Please try again.').message);
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <div className="chat-page">
      <div className="chat-heading">
        <div><span className="section-kicker">Evidence-grounded answers</span><h1>Chat with your documents</h1>
          <p>Ask a question across your ready documents or choose one document.</p></div>
      </div>
      {documentsError && <div className="notice notice--error" role="alert">{documentsError}</div>}
      <section className="panel chat-panel" aria-label="Document chat">
        <div className="chat-toolbar">
          <label htmlFor="chat-document">Search in</label>
          <select id="chat-document" value={documentId} onChange={(event) => {
            setDocumentId(event.target.value);
            setConversationId(null);
            setMessages([]);
            setError('');
          }}
            disabled={documentsLoading || submitting}>
            <option value="">All ready documents</option>
            {documents.map((document) => <option key={document.id} value={document.id}>{document.filename}</option>)}
          </select>
          {documentsLoading && <span role="status">Loading documents…</span>}
          {!documentsLoading && !documentsError && documents.length === 0 && <span>No ready documents yet</span>}
        </div>
        <div className="chat-messages" ref={messageListRef} aria-live="polite" aria-label="Conversation messages">
          {messages.length === 0 && !submitting && (
            <div className="chat-empty"><span className="chat-empty-mark" aria-hidden="true">?</span>
              <h2>Ask your first question</h2><p>Answers are based on the documents you have indexed.</p></div>
          )}
          {messages.map((message, index) => message.role === 'USER' ? (
            <article className="chat-message chat-message--user" key={'user-' + index}>
              <span className="chat-message-label">You</span><p>{message.content}</p>
            </article>
          ) : (
            <article className="chat-message chat-message--assistant" key={'assistant-' + index}>
              <div className="answer-heading"><span className="chat-message-label">DocuMind</span>
                {message.blocked ? <span className="answer-badge answer-badge--blocked">Request blocked</span>
                  : message.grounded ? <span className="answer-badge">Grounded in your documents</span>
                    : <span className="answer-badge answer-badge--muted">Not found in your documents</span>}</div>
              <p className="answer-text">{message.answer}</p>
              {message.sources?.length > 0 && <ul className="citation-list" aria-label="Sources">
                {message.sources.map((source) => <li key={source.chunkId}>
                  <span className="citation-marker" aria-hidden="true">↗</span>
                  <span>{citationLocation(source)}</span>
                  {source.score !== null && source.score !== undefined && <span className="citation-score">{Math.round(source.score * 100)}% match</span>}
                </li>)}
              </ul>}
            </article>
          ))}
          {submitting && <div className="chat-pending" role="status"><span className="loading-spinner" aria-hidden="true" />Searching your documents…</div>}
        </div>
        {error && <div className="notice notice--error chat-error" role="alert">{error}</div>}
        <form className="chat-composer" onSubmit={submitQuestion}>
          <label className="sr-only" htmlFor="chat-question">Ask a question</label>
          <textarea id="chat-question" rows="2" maxLength={1000} placeholder="Ask a question about your documents…"
            value={question} onChange={(event) => setQuestion(event.target.value)} disabled={submitting}
            onKeyDown={(event) => { if (event.key === 'Enter' && !event.shiftKey) { event.preventDefault(); event.currentTarget.form.requestSubmit(); } }} />
          <div className="chat-composer-footer"><span>{question.length}/1000</span>
            <button type="submit" className="button button--primary" disabled={!question.trim() || submitting}>
              {submitting ? 'Asking…' : 'Ask question'}
            </button></div>
        </form>
      </section>
    </div>
  );
}
