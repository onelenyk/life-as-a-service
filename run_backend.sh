#!/bin/bash

# Script to run the FastAPI backend server
echo "Starting FastAPI backend server..."

# Check if we're in the correct directory
if [ ! -f "backend/app/main.py" ]; then
    echo "Error: backend/app/main.py not found. Please run this script from the project root directory."
    exit 1
fi

# Check if virtual environment exists
if [ ! -d "backend/venv" ]; then
    echo "Creating virtual environment..."
    cd backend
    python3 -m venv venv
    cd ..
fi

# Activate virtual environment and install dependencies
echo "Activating virtual environment and installing dependencies..."
cd backend
source venv/bin/activate

# Upgrade pip
pip install --upgrade pip

# Install requirements (skip problematic packages)
pip install fastapi uvicorn python-dotenv

# Run the server
echo "Starting server on http://0.0.0.0:8000"
echo "Press Ctrl+C to stop the server"
echo ""
echo "API Documentation will be available at:"
echo "  - Swagger UI: http://0.0.0.0:8000/docs"
echo "  - ReDoc: http://0.0.0.0:8000/redoc"
echo ""

# Run uvicorn server
uvicorn app.main:app --host 0.0.0.0 --port 8000 --reload
