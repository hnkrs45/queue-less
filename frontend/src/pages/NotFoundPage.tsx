import { Link } from 'react-router-dom'

export function NotFoundPage() {
  return (
    <section className="space-y-3">
      <h1 className="text-2xl font-bold text-slate-900">Page not found</h1>
      <p className="text-slate-700">
        Check the link, or <Link to="/" className="text-blue-800 underline">choose a service</Link>.
      </p>
    </section>
  )
}
