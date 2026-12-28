/*
 * Shares field validation, server errors and submission state across account forms.
 */
import { useId, useState } from 'react';
import { Link, useLocation } from 'react-router-dom';
import { useAuth } from '../hooks/useAuth.js';
import { describeApiError } from '../utils/apiError.js';
import { validateAuthFields } from '../utils/validation.js';

// Render either the existing-account login or new-account registration form.
export default function AuthForm({ mode }) {
  const { login, register } = useAuth();
  const location = useLocation();
  const accountMode = mode === 'register';
  const formId = useId();
  const [fields, setFields] = useState({ displayName: '', email: '', password: '' });
  const [fieldErrors, setFieldErrors] = useState({});
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);
  const [passwordVisible, setPasswordVisible] = useState(false);

  // Update one input and remove its previous field-level error.
  function changeField(event) {
    const { name, value } = event.target;
    setFields((current) => ({ ...current, [name]: value }));
    setFieldErrors((current) => ({ ...current, [name]: undefined }));
    setError('');
  }

  // Validate the form and submit the exact backend authentication contract.
  async function submit(event) {
    event.preventDefault();
    if (busy) return;
    const errors = validateAuthFields(fields, mode);
    setFieldErrors(errors);
    setError('');
    if (Object.keys(errors).length) return;
    setBusy(true);
    const payload = { email: fields.email.trim(), password: fields.password };
    try {
      if (accountMode) await register({ ...payload, displayName: fields.displayName.trim() });
      else await login(payload);
    } catch (failure) {
      const details = describeApiError(failure, accountMode
        ? 'Your account could not be created. Please try again.'
        : 'Unable to sign in. Please check your credentials or connection.');
      setFieldErrors(details.fieldErrors);
      setError(details.message);
    } finally {
      setBusy(false);
    }
  }

  // Keep validation descriptions associated with the corresponding inputs.
  function inputProps(name, placeholder, type = 'text') {
    return {
      id: formId + '-' + name, name, type, value: fields[name], placeholder,
      onChange: changeField, required: true,
      'aria-invalid': Boolean(fieldErrors[name]),
      'aria-describedby': fieldErrors[name] ? formId + '-' + name + '-error' : undefined,
    };
  }

  return (
    <div className="auth-form-wrap">
      <div className="auth-form-heading">
        <span className="section-kicker">{accountMode ? 'Create your workspace' : 'Welcome back'}</span>
        <h1>{accountMode ? 'Create an account' : 'Sign in'}</h1>
        <p>{accountMode ? 'Register to organize and index your own documents.' : 'Sign in to access your document workspace.'}</p>
      </div>
      <form className="auth-form" onSubmit={submit} noValidate>
        {error && <div className="notice notice--error" role="alert">{error}</div>}
        {accountMode && (
          <div className="form-field">
            <label htmlFor={formId + '-displayName'}>Full name</label>
            <input {...inputProps('displayName', 'Your name')} autoComplete="name" maxLength={100} />
            {fieldErrors.displayName && <p className="field-error" id={formId + '-displayName-error'}>{fieldErrors.displayName}</p>}
          </div>
        )}
        <div className="form-field">
          <label htmlFor={formId + '-email'}>Email address</label>
          <input {...inputProps('email', 'you@example.com', 'email')} autoComplete="email" maxLength={254} />
          {fieldErrors.email && <p className="field-error" id={formId + '-email-error'}>{fieldErrors.email}</p>}
        </div>
        <div className="form-field">
          <label htmlFor={formId + '-password'}>Password</label>
          <div className="password-field">
            <input {...inputProps('password', accountMode ? 'Create a password' : 'Enter your password', passwordVisible ? 'text' : 'password')}
              autoComplete={accountMode ? 'new-password' : 'current-password'} />
            <button type="button" className="password-toggle" onClick={() => setPasswordVisible((visible) => !visible)}
              aria-label={passwordVisible ? 'Hide password' : 'Show password'}>{passwordVisible ? 'Hide' : 'Show'}</button>
          </div>
          {fieldErrors.password
            ? <p className="field-error" id={formId + '-password-error'}>{fieldErrors.password}</p>
            : accountMode && <p className="field-hint">At least 8 and at most 72 UTF-8 bytes.</p>}
        </div>
        <button type="submit" className="button button--primary auth-submit" disabled={busy}>
          {busy ? (accountMode ? 'Creating account…' : 'Signing in…') : (accountMode ? 'Create account' : 'Sign in')}
        </button>
      </form>
      <p className="auth-switch">
        {accountMode ? 'Already have an account? ' : 'New to DocuMind? '}
        <Link to={accountMode ? '/login' : '/register'} state={location.state}>{accountMode ? 'Sign in' : 'Create an account'}</Link>
      </p>
    </div>
  );
}
