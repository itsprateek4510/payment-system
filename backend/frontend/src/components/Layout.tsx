import { Link, NavLink, Outlet } from "react-router-dom";
import { useAuth } from "../auth/AuthContext";

export function Layout() {
  const { auth, logout } = useAuth();
  return (
    <div className="app">
      <header className="topbar">
        <Link to="/" className="brand">
          <span className="brand-mark">₹</span>
          <span>UPI Offline Mesh</span>
        </Link>
        <nav className="nav">
          <NavLink to="/" end>Dashboard</NavLink>
          <NavLink to="/mesh">Mesh Demo</NavLink>
          {auth ? <button className="link-btn" onClick={logout}>Logout ({auth.username})</button> : <NavLink to="/login">Admin login</NavLink>}
        </nav>
      </header>
      <main className="main"><Outlet /></main>
      <footer className="footer">Real QR pay flow + mesh packet-ingest path (idempotent settle-once).</footer>
    </div>
  );
}
