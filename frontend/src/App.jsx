import { useState } from 'react'
import axios from 'axios'

export default function App() {
  const [q, setQ] = useState('')
  const [data, setData] = useState(null)
  const [error, setError] = useState('')

  const search = async (e) => {
    e.preventDefault()
    setError('')
    try {
      const res = await axios.get('/api/v1/search', { params: { q } })
      setData(res.data)
    } catch (err) {
      setError('Backend not reachable. Is Spring Boot running on port 8080?')
    }
  }

  return (
    <div style={{ maxWidth: 700, margin: '60px auto', fontFamily: 'sans-serif' }}>
      <h1>Search Engine</h1>
      <form onSubmit={search}>
        <input value={q} onChange={(e) => setQ(e.target.value)}
          placeholder="Search..." style={{ width: '75%', padding: 10, fontSize: 16 }} />
        <button type="submit" style={{ padding: 10, marginLeft: 8 }}>Search</button>
      </form>
      {error && <p style={{ color: 'crimson' }}>{error}</p>}
      {data && (
        <div>
          <p>{data.total} results ({data.latencyMs} ms)</p>
          {data.results.map((r) => (
            <div key={r.pageId} style={{ marginBottom: 16 }}>
              <a href={r.url}>{r.title}</a>
              <div>{r.snippet}</div>
            </div>
          ))}
        </div>
      )}
    </div>
  )
}
