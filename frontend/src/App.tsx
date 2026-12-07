import { HashRouter, Navigate, Route, Routes } from "react-router-dom";
import { AuthProvider } from "./auth/AuthContext";
import { Layout } from "./components/Layout";
import { AdminDashboard } from "./pages/AdminDashboard";
import { LoginPage } from "./pages/LoginPage";
import { PayPage } from "./pages/PayPage";
import { MeshDemoPage } from "./pages/MeshDemoPage";

export default function App() {
  return (
    <AuthProvider>
      <HashRouter>
        <Routes>
          <Route element={<Layout />}>
            <Route path="/" element={<AdminDashboard />} />
            <Route path="/login" element={<LoginPage />} />
            <Route path="/mesh" element={<MeshDemoPage />} />
            <Route path="/pay/:paymentId" element={<PayPage />} />
            <Route path="*" element={<Navigate to="/" replace />} />
          </Route>
        </Routes>
      </HashRouter>
    </AuthProvider>
  );
}
