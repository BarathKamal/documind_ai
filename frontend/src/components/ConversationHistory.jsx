/* Displays saved conversations and lets the user open or start a chat. */

// Render loading, failure, empty, and selectable conversation-list states.
export default function ConversationHistory({ conversations, selectedId, loading, error, onOpen, onNew, onRetry }) {
  return (
    <aside className="panel conversation-panel" aria-label="Conversation history">
      <div className="conversation-panel-heading"><h2>History</h2>
        <button type="button" className="text-button" onClick={onNew}>New chat</button></div>
      {error && <div className="history-error" role="alert">{error}
        <button type="button" className="text-button" onClick={onRetry}>Retry</button></div>}
      {loading && conversations.length === 0 ? <p className="history-state" role="status">Loading conversations…</p>
        : !loading && conversations.length === 0 ? <p className="history-state">No saved conversations yet.</p>
          : <ul className="conversation-list">
            {conversations.map((item) => <li key={item.id}>
              <button type="button" className={'conversation-item' + (selectedId === item.id ? ' conversation-item--active' : '')}
                onClick={() => onOpen(item.id)} aria-current={selectedId === item.id ? 'page' : undefined}>
                <span>{item.title || 'Untitled conversation'}</span>
                <time>{item.updatedAt ? new Date(item.updatedAt).toLocaleDateString() : ''}</time>
              </button>
            </li>)}
          </ul>}
    </aside>
  );
}
