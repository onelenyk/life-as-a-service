#!/usr/bin/env python3
"""
Script to run the FastAPI backend server
"""

import os
import sys
import subprocess
import venv

def main():
    print("Starting FastAPI backend server...")
    
    # Check if we're in the correct directory
    if not os.path.exists("backend/app/main.py"):
        print("Error: backend/app/main.py not found. Please run this script from the project root directory.")
        sys.exit(1)
    
    # Change to backend directory
    os.chdir("backend")
    
    # Create virtual environment if it doesn't exist
    venv_path = "venv"
    if not os.path.exists(venv_path):
        print("Creating virtual environment...")
        venv.create(venv_path, with_pip=True)
    
    # Get python path from virtual environment
    if sys.platform == "win32":
        python_path = os.path.join(venv_path, "Scripts", "python")
        pip_path = os.path.join(venv_path, "Scripts", "pip")
    else:
        python_path = os.path.join(venv_path, "bin", "python")
        pip_path = os.path.join(venv_path, "bin", "pip")
    
    # Install/upgrade dependencies
    print("Installing dependencies...")
    subprocess.run([pip_path, "install", "--upgrade", "pip"], check=True)
    subprocess.run([pip_path, "install", "-r", "requirements.txt"], check=True)
    
    # Run the server
    print("\nStarting server on http://0.0.0.0:8000")
    print("Press Ctrl+C to stop the server")
    print("\nAPI Documentation will be available at:")
    print("  - Swagger UI: http://0.0.0.0:8000/docs")
    print("  - ReDoc: http://0.0.0.0:8000/redoc")
    print()
    
    try:
        subprocess.run([python_path, "-m", "uvicorn", "app.main:app", 
                      "--host", "0.0.0.0", "--port", "8000", "--reload"])
    except KeyboardInterrupt:
        print("\nServer stopped.")
    except subprocess.CalledProcessError as e:
        print(f"Error running server: {e}")
        sys.exit(1)

if __name__ == "__main__":
    main()
