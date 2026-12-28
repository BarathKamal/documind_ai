/*
 * Displays the registration route for new document owners.
 */
import AuthLayout from '../components/AuthLayout.jsx';
import AuthForm from '../components/AuthForm.jsx';

// Render the new-account authentication experience.
export default function Register() {
  return <AuthLayout><AuthForm mode="register" /></AuthLayout>;
}
