/*
 * Displays the sign-in route for existing DocuMind users.
 */
import AuthLayout from '../components/AuthLayout.jsx';
import AuthForm from '../components/AuthForm.jsx';

// Render the existing-account authentication experience.
export default function Login() {
  return <AuthLayout><AuthForm mode="login" /></AuthLayout>;
}
