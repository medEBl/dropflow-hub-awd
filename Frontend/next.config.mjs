/** @type {import('next').NextConfig} */
const nextConfig = {
  reactStrictMode: true,
  output: process.env.NEXT_OUTPUT, // "standalone" dans l'image Docker
  experimental: {
    cpus: 1,
  },
};

export default nextConfig;
