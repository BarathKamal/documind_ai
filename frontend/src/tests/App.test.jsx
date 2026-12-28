/* Verifies the app shell renders the expected foundation screen. */
import { render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { describe, expect, it } from 'vitest';
import App from '../App.jsx';

describe('App', () => {
  it('renders the DocuMind foundation welcome screen', () => {
    /* Confirm the initial shell is available for future feature routes. */
    render(<MemoryRouter><App /></MemoryRouter>);
    expect(screen.getByRole('heading', { name: 'DocuMind' })).toBeInTheDocument();
  });
});
