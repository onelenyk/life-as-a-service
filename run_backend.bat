@echo off
REM Script to run the FastAPI backend server on Windows

echo Starting FastAPI backend server...

REM Check if we're in the correct directory
if not exist "backend\app\main.py" (
    echo Error: backend\app\main.py not found. Please run this script from the project root directory.
    pause
    exit /b 1
)

REM Check if virtual environment exists
if not exist "backend\venv" (
    echo Creating virtual environment...
    cd backend
    python -m venv venv
    cd ..
)

REM Activate virtual environment and install dependencies
echo Activating virtual environment and installing dependencies...
cd backend
call venv\Scripts\activate.bat

REM Upgrade pip
python -m pip install --upgrade pip

REM Install requirements
pip install -r requirements.txt

REM Run the server
echo Starting server on http://0.0.0.0:8000
echo Press Ctrl+C to stop the server
echo.
echo API Documentation will be available at:
echo   - Swagger UI: http://0.0.0.0:8000/docs
echo   - ReDoc: http://0.0.0.0:8000/redoc
echo.

REM Run uvicorn server
uvicorn app.main:app --host 0.0.0.0 --port 8000 --reload

pause
