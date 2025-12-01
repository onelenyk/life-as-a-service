from fastapi import FastAPI
from fastapi.middleware.cors import CORSMiddleware

app = FastAPI(title="Hello World API", version="1.0.0")

# Enable CORS for all origins (for development)
app.add_middleware(
    CORSMiddleware,
    allow_origins=["*"],
    allow_credentials=True,
    allow_methods=["*"],
    allow_headers=["*"],
)

@app.get("/")
async def root():
    """Root endpoint - returns a greeting"""
    return {"message": "Hello, World!"}

@app.get("/hello")
async def hello():
    """Simple hello endpoint"""
    return {"message": "Hello from FastAPI!"}

@app.get("/hello/{name}")
async def hello_name(name: str):
    """Personalized hello endpoint"""
    return {"message": f"Hello, {name}!"}

@app.get("/health")
async def health():
    """Health check endpoint"""
    return {"status": "healthy", "service": "hello-world"}

if __name__ == "__main__":
    import uvicorn
    uvicorn.run(app, host="0.0.0.0", port=8000)
