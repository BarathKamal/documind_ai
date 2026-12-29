/* Provides document-scoped question submission and evidence-citation display. */
import { useEffect, useRef, useState } from 'react';
import { askQuestion, getConversationHistory } from '../services/chatService.js';
import { listDocuments } from '../services/documentService.js';
import { describeApiError } from '../utils/apiError.js';
import ConversationHistory from '../components/ConversationHistory.jsx';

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

// Adapt persisted history message content to the live chat display shape.
function mapHistoryMessages(items) {
  return items.map((message) => message.role === 'ASSISTANT'
    ? { ...message, answer: message.content }
    : message);
}

// Render the first question and answer experience without mixing history navigation into this task.
export default function Chat() {
  const [documents, setDocuments] = useState([]);
  const [documentsLoading, setDocumentsLoading] = useState(true);
  const [documentsError, setDocumentsError] = useState('');
  const [conversations, setConversations] = useState([]);
  const [historyLoading, setHistoryLoading] = useState(true);
  const [historyError, setHistoryError] = useState('');
  const [historyPage, setHistoryPage] = useState(0);
  const [historyTotalPages, setHistoryTotalPages] = useState(0);
  const [documentId, setDocumentId] = useState('');
  const [question, setQuestion] = useState('');
  const [messages, setMessages] = useState([]);
  const [conversationId, setConversationId] = useState(null);
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState('');
  const messageListRef = useRef(null);
  const historyRequestRef = useRef(null);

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
    const controller = new AbortController();
    // Load the signed-in owner's latest conversation summaries.
    async function loadConversations() {
      setHistoryLoading(true);
      try {
        const result = await getConversationHistory({ page: 0, size: 20, signal: controller.signal });
        if (!controller.signal.aborted) setConversations(result.items);
      } catch (failure) {
        if (!controller.signal.aborted) {
          setHistoryError(describeApiError(failure, 'Unable to load conversation history.').message);
        }
      } finally {
        if (!controller.signal.aborted) setHistoryLoading(false);
      }
    }
    loadConversations();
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
      try {
        const history = await getConversationHistory({ page: 0, size: 20 });
        setConversations(history.items);
      } catch {
        // Keep the answer visible if refreshing the independent history list fails.
      }
    } catch (failure) {
      setError(describeApiError(failure, 'Your question could not be answered. Please try again.').message);
    } finally {
      setSubmitting(false);
    }
  }

  // Load one saved conversation page with its persisted answers and citation metadata.
  async function openConversation(id, page = 0) {
    historyRequestRef.current?.abort();
    const controller = new AbortController();
    historyRequestRef.current = controller;
    setConversationId(id);
    setDocumentId('');
    setMessages([]);
    setQuestion('');
    setHistoryError('');
    setHistoryLoading(true);
    setHistoryPage(page);
    try {
      const result = await getConversationHistory({ conversationId: id, page, size: 20, signal: controller.signal });
      if (!controller.signal.aborted && historyRequestRef.current === controller) {
        setMessages(mapHistoryMessages(result.items));
        setHistoryTotalPages(result.totalPages);
        setError('');
      }
    } catch (failure) {
      if (!controller.signal.aborted && historyRequestRef.current === controller) {
        setHistoryError(describeApiError(failure, 'Unable to open this conversation.').message);
      }
    } finally {
      if (!controller.signal.aborted && historyRequestRef.current === controller) setHistoryLoading(false);
    }
  }

  // Start an empty exchange without deleting existing saved conversations.
  function startNewConversation() {
    historyRequestRef.current?.abort();
    historyRequestRef.current = null;
    setConversationId(null);
    setMessages([]);
    setQuestion('');
    setError('');
    setHistoryError('');
    setHistoryTotalPages(0);
    setHistoryPage(0);
  }

  // Retry the current history-list or saved-conversation request after a failure.
  async function retryHistory() {
    if (conversationId !== null) {
      await openConversation(conversationId, historyPage);
      return;
    }
    setHistoryLoading(true);
    setHistoryError('');
    try {
      const result = await getConversationHistory({ page: 0, size: 20 });
      setConversations(result.items);
    } catch (failure) {
      setHistoryError(describeApiError(failure, 'Unable to load conversation history.').message);
    } finally {
      setHistoryLoading(false);
    }
  }

  return (
    <div className="chat-page">
      <div className="chat-heading">
        <div><span className="section-kicker">Evidence-grounded answers</span><h1>Chat with your documents</h1>
          <p>Ask a question across your ready documents or choose one document.</p></div>
      </div>
      {documentsError && <div className="notice notice--error" role="alert">{documentsError}</div>}
      <div className="chat-workspace">
      <ConversationHistory conversations={conversations} selectedId={conversationId} loading={historyLoading}
        error={historyError} onOpen={openConversation} onNew={startNewConversation} onRetry={retryHistory} />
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
          {historyLoading && conversationId !== null ? <div className="chat-pending" role="status">Loading conversation…</div>
            : messages.length === 0 && !submitting && (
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
              <p className="answer-text">{message.answer ?? message.content}</p>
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
        {conversationId !== null && historyTotalPages > 1 && <div className="history-pagination">
          <button type="button" className="button button--outline" disabled={historyPage === 0 || historyLoading}
            onClick={() => openConversation(conversationId, historyPage - 1)}>Newer messages</button>
          <span>Page {historyPage + 1} of {historyTotalPages}</span>
          <button type="button" className="button button--outline" disabled={historyPage + 1 >= historyTotalPages || historyLoading}
            onClick={() => openConversation(conversationId, historyPage + 1)}>Older messages</button>
        </div>}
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
    </div>
  );
}
