import { useEffect, useRef, useState } from 'react'
import axios from 'axios'
import './styles.css'

function escapeRegex(s) {
  return s.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')
}

function HighlightedText({ text, query }) {
  if (!text) return null
  const terms = (query || '')
    .trim()
    .split(/\s+/)
    .filter((t) => t.length >= 2)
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

  useEffect(() => {
    axios
      .get('/api/v1/filters')
      .then((res) => setFilters(res.data || { domains: [], languages: [] }))
      .catch(() => {})
  }, [])

  // Debounced autocomplete (200ms) with AbortController
  useEffect(() => {
    if (skipSuggestRef.current) {
      skipSuggestRef.current = false
      return
    }
    if (q.trim().length < 2) {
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

  const totalPages = data ? Math.max(1, Math.ceil(data.total / size)) : 0

  return (
    <div className="page">
      <div className="header">
        <h1>Search Engine</h1>
        <p className="subtitle">Custom Oracle Inverted Index + Okapi BM25</p>
      </div>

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
            placeholder="Search Spring Boot docs (e.g. spring boot actuator)..."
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
            data.results.map((r) => (
              <div className="result-card" key={r.pageId}>
                <div className="result-top">
                  <a className="result-title" href={r.url} target="_blank" rel="noreferrer">
                    <HighlightedText text={r.title || r.url} query={activeQuery} />
                  </a>
                  <span className="score-badge">BM25 {r.score}</span>
                </div>
                <div className="result-url">{r.url}</div>
                <p className="result-snippet">
                  <HighlightedText text={r.snippet} query={activeQuery} />
                </p>
              </div>
            ))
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
