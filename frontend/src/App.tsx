import { BrowserRouter, Route, Routes } from 'react-router-dom'
import { AuthProvider } from './auth'
import { Layout } from './components/Layout'
import { AdminConsolePage } from './pages/AdminConsolePage'
import { AuthPage } from './pages/AuthPage'
import { MyTicketsPage } from './pages/MyTicketsPage'
import { NotFoundPage } from './pages/NotFoundPage'
import { OperatorDeskPage } from './pages/OperatorDeskPage'
import { PublicBoardPage } from './pages/PublicBoardPage'
import { QrPrintPage } from './pages/QrPrintPage'
import { ServicePublicPage } from './pages/ServicePublicPage'
import { ServicesListPage } from './pages/ServicesListPage'
import { TicketLivePage } from './pages/TicketLivePage'

export function App() {
  return (
    <AuthProvider>
      <BrowserRouter>
        <Layout>
          <Routes>
            <Route path="/" element={<ServicesListPage />} />
            <Route path="/login" element={<AuthPage />} />
            <Route path="/services/:id" element={<ServicePublicPage />} />
            <Route path="/queues/:id/board" element={<PublicBoardPage />} />
            <Route path="/me/tickets" element={<MyTicketsPage />} />
            <Route path="/tickets/:id" element={<TicketLivePage />} />
            <Route path="/desk" element={<OperatorDeskPage />} />
            <Route path="/admin" element={<AdminConsolePage />} />
            <Route path="/admin/services/:id/qr" element={<QrPrintPage />} />
            <Route path="*" element={<NotFoundPage />} />
          </Routes>
        </Layout>
      </BrowserRouter>
    </AuthProvider>
  )
}
