/* Renders one user or assistant message with its outcome and verified citations. */

// Format a source location while preserving a null page as document-only metadata.
function citationLocation(source) {
  return source.page ? source.document + ', page ' + source.page : source.document;
}

// Display one chat exchange item and any source citations saved for its answer.
export default function ChatMessage({ message }) {
  if (message.role === 'USER') {
    return <article className="chat-message chat-message--user">
      <span className="chat-message-label">You</span><p>{message.content}</p>
    </article>;
  }

  return (
    <article className="chat-message chat-message--assistant">
      <div className="answer-heading flex flex-wrap items-center justify-between gap-[10px]"><span className="chat-message-label">DocuMind</span>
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
  );
}
