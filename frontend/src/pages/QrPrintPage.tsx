import { useEffect, useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import { apiFetchWithRetry, apiUrl } from '../api'
import type { ServicePublicResponse } from '../types'

export function QrPrintPage() {
  const { id } = useParams<{ id: string }>()
  const [service, setService] = useState<ServicePublicResponse | null>(null)

  useEffect(() => {
    if (!id) return
    void apiFetchWithRetry<ServicePublicResponse>(`/api/v1/services/${id}`).then(setService)
  }, [id])

  if (!id) return null
  const publicLink = `${window.location.origin}/services/${id}`

  return (
    <section className="max-w-lg mx-auto bg-white border border-slate-200 rounded-xl p-8 text-center space-y-5 shadow-xs">
      <p className="text-xs font-semibold uppercase tracking-wide text-blue-800">
        {service?.departmentName ?? 'Campus Service Desk'}
      </p>
      <h1 className="text-3xl font-bold text-slate-900">
        {service?.name ?? 'Join Queue'}
      </h1>
      <p className="text-sm text-slate-700">
        Scan this QR code or open the link below to join the virtual queue from your phone.
      </p>

      <div className="flex flex-col sm:flex-row items-center justify-center gap-6 py-4">
        <img
          src={apiUrl(`/api/v1/services/${id}/qr?size=260`)}
          alt={`QR code for ${service?.name ?? 'service queue'}`}
          className="w-56 h-56 border border-slate-300 rounded-lg p-2 bg-white"
        />
        <div className="text-left space-y-2 max-w-xs">
          <p className="text-xs font-semibold uppercase text-slate-600">Text link</p>
          <a href={publicLink} className="text-sm font-mono text-blue-800 underline break-all">
            {publicLink}
          </a>
        </div>
      </div>

      <div className="no-print flex justify-center gap-3 pt-2">
        <button
          type="button"
          onClick={() => window.print()}
          className="bg-blue-700 hover:bg-blue-800 text-white px-5 py-2 rounded-lg text-sm font-semibold cursor-pointer"
        >
          Print poster
        </button>
        <Link
          to="/admin"
          className="border border-slate-300 px-5 py-2 rounded-lg text-sm font-medium text-slate-800"
        >
          Back to Admin
        </Link>
      </div>
    </section>
  )
}
