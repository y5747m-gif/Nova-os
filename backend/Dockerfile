# Safa backend image ----------------------------------------------------
# Demucs needs PyTorch. The CPU image is the smallest that runs anywhere.
# For a GPU server, replace the base image with a pytorch CUDA image
# (e.g. pytorch/pytorch:2.4.1-cuda12.1-cudnn9-runtime) and it will use CUDA.
FROM python:3.11-slim

ENV PYTHONUNBUFFERED=1 \
    PIP_NO_CACHE_DIR=1

# ffmpeg is required for decoding/encoding.
RUN apt-get update \
 && apt-get install -y --no-install-recommends ffmpeg \
 && rm -rf /var/lib/apt/lists/*

WORKDIR /app

COPY requirements.txt .
RUN pip install --upgrade pip \
 && pip install -r requirements.txt

COPY app ./app

EXPOSE 8000

# Single worker keeps the in-process queue consistent. Scale by running
# more containers behind a load balancer if traffic grows.
CMD ["uvicorn", "app.main:app", "--host", "0.0.0.0", "--port", "8000", "--workers", "1"]
