import { useEffect, useRef, useState } from 'react'
import axios from 'axios'
import './styles.css'

const TOKEN_KEY = 'search_engine_jwt'

function escapeRegex(s) {
  return s.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')
}

function HighlightedText({ text, query }) {
  if (!text) return null
  const terms = (query || '')
    .replace(/"/g, ' ')
    .trim()
    .split(/\s+/)
    .filter((t) => t.length >= 2 && !t.startsWith('-'))
  if (terms.length === 0) return text

  const pattern = new RegExp(`(${terms.map(escapeRegex).join('|')})`, 'gi')
  const parts = text.split(pattern)
  return parts.map((part, i) =>
    i % 2 === 1 ? <mark key={i}>{part}</mark> : <span key={i}>{part}</span>
  )
}

export default function App() {
  const [q, setQ] = useState('')
  const [activeQuery, setActiveQuery] = useState('')
  const [domain, setDomain] = useState('')
  const [lang, setLang] = useState('')
  const [page, setPage] = useState(0)
  const [size, setSize] = useState(10)

  const [filters, setFilters] = useState({ domains: [], languages: [] })
  const [suggestions, setSuggestions] = useState([])
  const [showSuggestions, setShowSuggestions] = useState(false)
  const [selectedSuggestion, setSelectedSuggestion] = useState(-1)

  const [data, setData] = useState(null)
  const [loading, setLoading] = useState(false)
  const [error, setError] = useState('')
  const skipSuggestRef = useRef(false)

  // Auth + Bookmarks state
  const [token, setToken] = useState(() => localStorage.getItem(TOKEN_KEY) || '')
  const [user, setUser] = useState(null)
  const [bookmarks, setBookmarks] = useState([])
  const [showBookmarks, setShowBookmarks] = useState(false)
  const [showAuthModal, setShowAuthModal] = useState(false)
  const [authMode, setAuthMode] = useState('login')
  const [authEmail, setAuthEmail] = useState('')
  const [authPassword, setAuthPassword] = useState('')
  const [authError, setAuthError] = useState('')
  const [authBusy, setAuthBusy] = useState(false)

  const authHeaders = token ? { Authorization: `Bearer ${token}` } : {}
  const bookmarkedIds = new Set(bookmarks.map((b) => b.pageId))

  useEffect(() => {
    axios
      .get('/api/v1/filters')
      .then((res) => setFilters(res.data || { domains: [], languages: [] }))
      .catch(() => {})
  }, [])

  // Validate saved JWT and load user bookmarks
  useEffect(() => {
    if (!token) {
      setUser(null)
      setBookmarks([])
      return
    }
    const headers = { Authorization: `Bearer ${token}` }
    axios
      .get('/api/v1/auth/me', { headers })
      .then((res) => {
        setUser(res.data)
        return axios.get('/api/v1/bookmarks', { headers })
      })
      .then((res) => setBookmarks(res.data || []))
      .catch(() => {
        localStorage.removeItem(TOKEN_KEY)
        setToken('')
        setUser(null)
        setBookmarks([])
      })
  }, [token])

  // Debounced autocomplete (200ms) with AbortController
  useEffect(() => {
    if (skipSuggestRef.current) {
      skipSuggestRef.current = false
      return
    }
    if (q.trim().length < 2 || q.includes('"') || q.includes(' -')) {
      setSuggestions([])
      return
    }
    const controller = new AbortController()
    const timer = setTimeout(() => {
      axios
        .get('/api/v1/suggest', {
          params: { prefix: q, limit: 8 },
          signal: controller.signal,
        })
        .then((res) => {
          setSuggestions(res.data || [])
          setSelectedSuggestion(-1)
        })
        .catch(() => {})
    }, 200)
    return () => {
      clearTimeout(timer)
      controller.abort()
    }
  }, [q])

  const runSearch = async (queryText, nextPage = 0, nextDomain = domain, nextLang = lang, nextSize = size) => {
    const trimmed = queryText.trim()
    if (!trimmed) return
    setLoading(true)
    setError('')
    setShowSuggestions(false)
    try {
      const params = { q: trimmed, page: nextPage, size: nextSize }
      if (nextDomain) params.domain = nextDomain
      if (nextLang) params.lang = nextLang
      const res = await axios.get('/api/v1/search', { params })
      setData(res.data)
      setActiveQuery(trimmed)
      setPage(nextPage)
    } catch {
      setError('Backend not reachable. Is Spring Boot running on port 8082?')
    } finally {
      setLoading(false)
    }
  }

  const handleSubmit = (e) => {
    e.preventDefault()
    runSearch(q, 0)
  }

  const pickSuggestion = (value) => {
    skipSuggestRef.current = true
    setQ(value)
    setSuggestions([])
    setShowSuggestions(false)
    runSearch(value, 0)
  }

  const handleKeyDown = (e) => {
    if (!showSuggestions || suggestions.length === 0) return
    if (e.key === 'ArrowDown') {
      e.preventDefault()
      setSelectedSuggestion((i) => Math.min(i + 1, suggestions.length - 1))
    } else if (e.key === 'ArrowUp') {
      e.preventDefault()
      setSelectedSuggestion((i) => Math.max(i - 1, -1))
    } else if (e.key === 'Enter' && selectedSuggestion >= 0) {
      e.preventDefault()
      pickSuggestion(suggestions[selectedSuggestion])
    } else if (e.key === 'Escape') {
      setShowSuggestions(false)
    }
  }

  const handleAuthSubmit = async (e) => {
    e.preventDefault()
    setAuthError('')
    setAuthBusy(true)
    try {
      const endpoint = authMode === 'login' ? '/api/v1/auth/login' : '/api/v1/auth/register'
      const res = await axios.post(endpoint, { email: authEmail, password: authPassword })
      localStorage.setItem(TOKEN_KEY, res.data.token)
      setToken(res.data.token)
      setShowAuthModal(false)
      setAuthPassword('')
    } catch (err) {
      setAuthError(err.response?.data?.error || 'Authentication failed')
    } finally {
      setAuthBusy(false)
    }
  }

  const handleSignOut = () => {
    localStorage.removeItem(TOKEN_KEY)
    setToken('')
    setUser(null)
    setBookmarks([])
    setShowBookmarks(false)
  }

  const toggleBookmark = async (item) => {
    if (!user) {
      setAuthMode('login')
      setShowAuthModal(true)
      return
    }
    const isSaved = bookmarkedIds.has(item.pageId)
    try {
      if (isSaved) {
        await axios.delete(`/api/v1/bookmarks/${item.pageId}`, { headers: authHeaders })
        setBookmarks((prev) => prev.filter((b) => b.pageId !== item.pageId))
      } else {
        await axios.post(`/api/v1/bookmarks/${item.pageId}`, {}, { headers: authHeaders })
        setBookmarks((prev) => [...prev, { pageId: item.pageId, url: item.url, title: item.title }])
      }
    } catch {}
  }

  const recordClick = (pageId, rankPosition) => {
    axios.post('/api/v1/clicks', { logId: null, pageId, rankPosition }).catch(() => {})
  }

  const totalPages = data ? Math.max(1, Math.ceil(data.total / size)) : 0

  return (
    <div className="page">
      <div className="topbar">
        <div className="header">
          <h1>Search Engine</h1>
          <p className="subtitle">Oracle Inverted Index · Okapi BM25 + PageRank · Phrase &amp; Exclude</p>
        </div>
        <div className="auth-bar">
          {user ? (
            <>
              <span className="user-pill">{user.email}</span>
              <button
                type="button"
                className="ghost-btn"
                onClick={() => setShowBookmarks((s) => !s)}
              >
                Bookmarks ({bookmarks.length})
              </button>
              <button type="button" className="ghost-btn" onClick={handleSignOut}>
                Sign out
              </button>
            </>
          ) : (
            <button
              type="button"
              className="ghost-btn"
              onClick={() => {
                setAuthMode('login')
                setAuthError('')
                setShowAuthModal(true)
              }}
            >
              Sign in
            </button>
          )}
        </div>
      </div>

      {showAuthModal && (
        <div className="modal-backdrop" onClick={() => setShowAuthModal(false)}>
          <div className="modal-card" onClick={(e) => e.stopPropagation()}>
            <h2>{authMode === 'login' ? 'Sign in' : 'Create account'}</h2>
            <form onSubmit={handleAuthSubmit} className="auth-form">
              <input
                type="email"
                required
                placeholder="Email"
                value={authEmail}
                onChange={(e) => setAuthEmail(e.target.value)}
              />
              <input
                type="password"
                required
                minLength={6}
                placeholder="Password (min 6 chars)"
                value={authPassword}
                onChange={(e) => setAuthPassword(e.target.value)}
              />
              {authError && <div className="error">{authError}</div>}
              <button type="submit" className="search-btn" disabled={authBusy}>
                {authBusy ? '...' : authMode === 'login' ? 'Sign in' : 'Register'}
              </button>
            </form>
            <button
              type="button"
              className="link-btn"
              onClick={() => {
                setAuthMode((m) => (m === 'login' ? 'register' : 'login'))
                setAuthError('')
              }}
            >
              {authMode === 'login' ? 'Need an account? Register' : 'Already have an account? Sign in'}
            </button>
          </div>
        </div>
      )}

      {showBookmarks && user && (
        <div className="bookmarks-panel">
          <div className="bookmarks-header">
            <strong>Saved Bookmarks ({bookmarks.length})</strong>
            <button type="button" className="link-btn" onClick={() => setShowBookmarks(false)}>
              Close
            </button>
          </div>
          {bookmarks.length === 0 ? (
            <p className="muted">No bookmarks yet. Click Save on any search result.</p>
          ) : (
            <ul className="bookmarks-list">
              {bookmarks.map((b) => (
                <li key={b.pageId}>
                  <a href={b.url} target="_blank" rel="noreferrer">{b.title || b.url}</a>
                  <button type="button" className="link-btn" onClick={() => toggleBookmark(b)}>
                    Remove
                  </button>
                </li>
              ))}
            </ul>
          )}
        </div>
      )}

      <div className="search-box">
        <form className="search-form" onSubmit={handleSubmit}>
          <input
            className="search-input"
            value={q}
            onChange={(e) => {
              setQ(e.target.value)
              setShowSuggestions(true)
            }}
            onFocus={() => setShowSuggestions(true)}
            onBlur={() => setTimeout(() => setShowSuggestions(false), 150)}
            onKeyDown={handleKeyDown}
            placeholder='Search docs (try "spring boot" -gradle or redis data types)...'
          />
          <button className="search-btn" type="submit" disabled={loading}>
            {loading ? '...' : 'Search'}
          </button>
        </form>

        {showSuggestions && suggestions.length > 0 && (
          <ul className="suggestions">
            {suggestions.map((s, idx) => (
              <li
                key={s}
                className={idx === selectedSuggestion ? 'active' : ''}
                onMouseDown={() => pickSuggestion(s)}
              >
                {s}
              </li>
            ))}
          </ul>
        )}
      </div>

      <div className="filters">
        <label>
          Domain
          <select
            value={domain}
            onChange={(e) => {
              const v = e.target.value
              setDomain(v)
              if (activeQuery) runSearch(activeQuery, 0, v, lang, size)
            }}
          >
            <option value="">All domains</option>
            {filters.domains.map((d) => (
              <option key={d} value={d}>{d}</option>
            ))}
          </select>
        </label>

        <label>
          Language
          <select
            value={lang}
            onChange={(e) => {
              const v = e.target.value
              setLang(v)
              if (activeQuery) runSearch(activeQuery, 0, domain, v, size)
            }}
          >
            <option value="">All languages</option>
            {filters.languages.map((l) => (
              <option key={l} value={l}>{l}</option>
            ))}
          </select>
        </label>

        <label>
          Per page
          <select
            value={size}
            onChange={(e) => {
              const v = Number(e.target.value)
              setSize(v)
              if (activeQuery) runSearch(activeQuery, 0, domain, lang, v)
            }}
          >
            <option value={10}>10</option>
            <option value={20}>20</option>
          </select>
        </label>

        {(domain || lang) && (
          <button
            type="button"
            className="clear-btn"
            onClick={() => {
              setDomain('')
              setLang('')
              if (activeQuery) runSearch(activeQuery, 0, '', '', size)
            }}
          >
            Clear filters
          </button>
        )}
      </div>

      {error && <div className="error">{error}</div>}

      {data && (
        <div>
          <div className="meta">
            {data.total} results for <strong>{data.query}</strong> ({data.latencyMs} ms)
          </div>

          {data.results.length === 0 ? (
            <p>No matching documents found.</p>
          ) : (
            data.results.map((r, idx) => {
              const saved = bookmarkedIds.has(r.pageId)
              return (
                <div className="result-card" key={r.pageId}>
                  <div className="result-top">
                    <a
                      className="result-title"
                      href={r.url}
                      target="_blank"
                      rel="noreferrer"
                      onClick={() => recordClick(r.pageId, page * size + idx + 1)}
                    >
                      <HighlightedText text={r.title || r.url} query={activeQuery} />
                    </a>
                    <div className="result-actions">
                      <button
                        type="button"
                        className={`bookmark-btn ${saved ? 'saved' : ''}`}
                        onClick={() => toggleBookmark(r)}
                      >
                        {saved ? '★ Saved' : '☆ Save'}
                      </button>
                      <span className="score-badge">BM25 {r.score}</span>
                    </div>
                  </div>
                  <div className="result-url">{r.url}</div>
                  <p className="result-snippet">
                    <HighlightedText text={r.snippet} query={activeQuery} />
                  </p>
                </div>
              )
            })
          )}

          {totalPages > 1 && (
            <div className="pagination">
              <button disabled={page === 0 || loading} onClick={() => runSearch(activeQuery, page - 1)}>
                Previous
              </button>
              <span>Page {page + 1} of {totalPages}</span>
              <button disabled={page + 1 >= totalPages || loading} onClick={() => runSearch(activeQuery, page + 1)}>
                Next
              </button>
            </div>
          )}
        </div>
      )}
    </div>
  )
}
