import { Component, type ReactNode } from 'react';
import { Icon } from '../common/WorkspaceUI';

export class WorkspaceErrorBoundary extends Component<{ children: ReactNode }, { failed: boolean }> {
  state = { failed: false };

  static getDerivedStateFromError() {
    return { failed: true };
  }

  render() {
    if (!this.state.failed) return this.props.children;

    return (
      <section className="sr-workspace-error" aria-labelledby="workspace-error-heading">
        <div className="sr-card sr-empty">
          <div role="alert">
            <span className="sr-avatar sr-danger"><Icon name="error" /></span>
            <h2 id="workspace-error-heading" className="sr-title">Sendrift stopped unexpectedly</h2>
            <p className="sr-muted">Reload this page to start Sendrift again.</p>
          </div>
          <div className="sr-workspace-error-actions">
            <button type="button" className="sr-button sr-primary" onClick={() => window.location.reload()}>
              Reload workspace
            </button>
            <a className="sr-button" href="/">Back to home</a>
          </div>
        </div>
      </section>
    );
  }
}
