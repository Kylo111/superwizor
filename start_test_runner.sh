#!/bin/bash

# Ensure running in the correct directory
cd "$(dirname "$0")"

# Check for python3
if ! command -v python3 &> /dev/null; then
    echo "Python 3 is required but not installed."
    exit 1
fi

# Create virtual environment if it doesn't exist
if [ ! -d "venv" ]; then
    echo "Creating virtual environment..."
    python3 -m venv venv
fi

# Activate virtual environment
source venv/bin/activate

# Install dependencies
echo "Installing dependencies..."
pip install streamlit google-generativeai openai python-dotenv regex requests

# Run the test runner
echo "Starting Orchestrator Test Runner..."
streamlit run test_runner.py
