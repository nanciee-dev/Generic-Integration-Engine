import React, { useEffect, useState, useCallback } from 'react';

const INGESTION_API = 'http://localhost:8081/api/v1/ingest';
const AUDIT_API = 'http://localhost:8084/api/v1/audit';

function SummaryCards({ summary }) {
  const statuses = ['DELIVERED', 'FAILED', 'TRANSFORMED', 'RECEIVED', 'SKIPPED_DUPLICATE'];
  return (
    <div className="cards">
      {statuses.map((status) => (
        <div key={status} className={`card card-${status.toLowerCase()}`}>
          <div className="card-value">{summary[status] || 0}</div>
          <div className="card-label">{status.replace('_', ' ')}</div>
        </div>
      ))}
    </div>
  );
}

function UploadForm({ onUploaded }) {
  const [file, setFile] = useState(null);
  const [format, setFormat] = useState('CSV');
  const [sourceSystem, setSourceSystem] = useState('PARTNER_A');
  const [mappingProfile, setMappingProfile] = useState('partnerA-claims-v1');
  const [message, setMessage] = useState(null);
  const [submitting, setSubmitting] = useState(false);

  const handleSubmit = async (e) => {
    e.preventDefault();
    if (!file) {
      setMessage({ type: 'error', text: 'Choose a file first.' });
      return;
    }
    setSubmitting(true);
    setMessage(null);
    try {
      const form = new FormData();
      form.append('file', file);
      const url = `${INGESTION_API}/file?format=${format}&sourceSystem=${encodeURIComponent(sourceSystem)}&mappingProfile=${encodeURIComponent(mappingProfile)}`;
      const res = await fetch(url, { method: 'POST', body: form });
      const data = await res.json();
      if (res.ok) {
        if (data.totalRows !== undefined) {
          // Multi-row CSV/TXT response
          setMessage({
            type: data.rejected > 0 ? 'error' : 'success',
            text: `${data.accepted}/${data.totalRows} row(s) accepted${data.rejected ? `, ${data.rejected} rejected` : ''}`
          });
        } else {
          // Single-record (JSON/XML) response
          setMessage({ type: 'success', text: `Accepted — recordId: ${data.recordId}` });
        }
        onUploaded && onUploaded();
      } else {
        setMessage({ type: 'error', text: data.reason || 'Rejected by ingestion service' });
      }
    } catch (err) {
      setMessage({ type: 'error', text: `Request failed: ${err.message}. Is ingestion-service running on :8081?` });
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <form className="upload-form" onSubmit={handleSubmit}>
      <h3>Test Ingestion</h3>
      <div className="form-row">
        <label>File</label>
        <input type="file" onChange={(e) => setFile(e.target.files[0])} />
      </div>
      <div className="form-row">
        <label>Format</label>
        <select value={format} onChange={(e) => setFormat(e.target.value)}>
          <option>CSV</option>
          <option>JSON</option>
          <option>XML</option>
          <option>TXT</option>
        </select>
      </div>
      <div className="form-row">
        <label>Source System</label>
        <input value={sourceSystem} onChange={(e) => setSourceSystem(e.target.value)} />
      </div>
      <div className="form-row">
        <label>Mapping Profile</label>
        <input value={mappingProfile} onChange={(e) => setMappingProfile(e.target.value)} />
      </div>
      <button type="submit" disabled={submitting}>
        {submitting ? 'Uploading…' : 'Upload & Ingest'}
      </button>
      {message && <p className={`message ${message.type}`}>{message.text}</p>}
    </form>
  );
}

function LogsTable({ logs }) {
  return (
    <table className="logs-table">
      <thead>
        <tr>
          <th>Record ID</th>
          <th>Source</th>
          <th>Profile</th>
          <th>Stage</th>
          <th>Status</th>
          <th>Detail</th>
          <th>Recorded At</th>
        </tr>
      </thead>
      <tbody>
        {logs.length === 0 && (
          <tr><td colSpan="7" className="empty">No audit logs yet — upload a file to see the pipeline in action.</td></tr>
        )}
        {logs.map((log) => (
          <tr key={log.id} className={`row-${log.status?.toLowerCase()}`}>
            <td>{log.recordId}</td>
            <td>{log.sourceSystem}</td>
            <td>{log.mappingProfile}</td>
            <td>{log.stage}</td>
            <td><span className={`badge badge-${log.status?.toLowerCase()}`}>{log.status}</span></td>
            <td className="detail">{log.detail}</td>
            <td>{log.recordedAt ? new Date(log.recordedAt).toLocaleString() : ''}</td>
          </tr>
        ))}
      </tbody>
    </table>
  );
}

export default function App() {
  const [summary, setSummary] = useState({});
  const [logs, setLogs] = useState([]);
  const [error, setError] = useState(null);

  const fetchData = useCallback(async () => {
    try {
      const [summaryRes, logsRes] = await Promise.all([
        fetch(`${AUDIT_API}/summary`),
        fetch(`${AUDIT_API}/logs`)
      ]);
      setSummary(await summaryRes.json());
      const logsData = await logsRes.json();
      setLogs(logsData.sort((a, b) => (b.id || 0) - (a.id || 0)));
      setError(null);
    } catch (err) {
      setError(`Could not reach audit-service on :8084 — is it running? (${err.message})`);
    }
  }, []);

  useEffect(() => {
    fetchData();
    const interval = setInterval(fetchData, 4000); // poll every 4s
    return () => clearInterval(interval);
  }, [fetchData]);

  return (
    <div className="app">
      <header>
        <h1>Generic Integration Engine — Dashboard</h1>
        <p className="subtitle">CSV / XML / JSON / SOAP ingestion → dynamic mapping → validation → routing → audit</p>
      </header>

      {error && <div className="banner error">{error}</div>}

      <SummaryCards summary={summary} />

      <div className="layout">
        <div className="left">
          <UploadForm onUploaded={fetchData} />
        </div>
        <div className="right">
          <h3>Audit Log ({logs.length} records)</h3>
          <LogsTable logs={logs} />
        </div>
      </div>
    </div>
  );
}
